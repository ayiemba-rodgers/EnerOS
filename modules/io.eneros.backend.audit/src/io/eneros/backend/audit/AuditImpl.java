package io.eneros.backend.audit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.eneros.backend.audit.KeycloakEvents.Found;
import io.eneros.backend.audit.KeycloakEvents.Position;
import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.Site;
import io.openems.common.exceptions.OpenemsException;

/**
 * The audit store. Takes events from other modules, and copies the changes of the
 * directory and the login events of Keycloak. See the Security and Access Control
 * Plan, section 18.
 */
@Designate(ocd = Config.class, factory = false)
@Component(//
		name = "EnerOS.Audit", //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		immediate = true //
)
public final class AuditImpl implements AuditLog {

	/** How far the directory and Keycloak were copied. Written after the records, so nothing is missed. */
	static final String POSITION = "position.json";

	private static final int INTERVAL = 10;

	private final Logger log = LoggerFactory.getLogger(AuditImpl.class);
	private final Clock clock = Clock.systemUTC();
	private final Object copyLock = new Object();
	private final Directory directory;
	private final int retentionMonths;
	private final Path positionFile;
	private final AuditFiles files;
	private final Repeats repeats = new Repeats(this::writeRepeated);
	private final KeycloakEvents keycloak;
	private final Runnable endCallback;
	private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(2,
			Thread.ofPlatform().daemon().name("EnerOS.Audit-", 0).factory());

	private long directoryRevision;
	private Position userEvents;
	private Position adminEvents;
	private LocalDate lastCleanup;
	private volatile boolean writeFailed;
	private boolean keycloakFailed;

	@Activate
	public AuditImpl(Config config, @Reference Directory directory) throws IOException {
		if (config.retentionMonths() < 1) {
			throw new IllegalArgumentException("Audit records must be kept for at least one month");
		}
		this.directory = directory;
		this.retentionMonths = config.retentionMonths();
		final var folder = folder(config.path());
		try {
			this.files = new AuditFiles(folder, this.clock);
		} catch (IOException e) {
			this.log.error("The audit store cannot start. No user can connect: {}", e.toString());
			throw e;
		}
		this.positionFile = folder.resolve(POSITION);
		this.readPosition();
		this.recordOrLog(own("start", Result.SUCCEEDED, null));
		this.endCallback = directory.onChange(this::copyDirectory);
		this.executor.scheduleWithFixedDelay(this::tick, 0, INTERVAL, TimeUnit.SECONDS);
		if (config.keycloakUrl().isBlank()) {
			this.keycloak = null;
			this.log.error("ALARM: No Keycloak address is set. Logins are not recorded");
		} else {
			this.keycloak = new KeycloakEvents(config.keycloakUrl(), config.realm(), config.clientId(),
					config.clientSecret());
			this.executor.scheduleWithFixedDelay(this::copyKeycloak, 0, INTERVAL, TimeUnit.SECONDS);
		}
		this.log.info("The audit store is active in {}", folder);
	}

	@Deactivate
	void deactivate() {
		this.endCallback.run();
		this.executor.shutdownNow();
		if (this.keycloak != null) {
			this.keycloak.close();
		}
		this.repeats.flush(this.clock.instant(), true);
		this.recordOrLog(own("stop", Result.SUCCEEDED, null));
	}

	private static Path folder(String path) throws IOException {
		if (!path.isBlank()) {
			return Path.of(path);
		}
		final var data = System.getProperty("openems.data.dir");
		if (data == null || data.isBlank()) {
			throw new IOException("No folder is set for the audit records");
		}
		return Path.of(data, "eneros", "audit");
	}

	private static AuditEvent own(String operation, Result result, String subject) {
		return new AuditEvent(Type.AUDIT, "audit store", null, null, operation, subject, result, null);
	}

	/*
	 * AuditLog
	 */

	@Override
	public void record(AuditEvent event) throws OpenemsException {
		try {
			this.write(event, 1, null, null);
		} catch (IOException e) {
			throw new OpenemsException("The action cannot be recorded");
		}
	}

	@Override
	public void recordRepeated(AuditEvent event) {
		this.repeats.add(event, this.clock.instant());
	}

	private boolean writeRepeated(AuditEvent event, int count) {
		try {
			this.write(event, count, null, null);
			return true;
		} catch (IOException e) {
			return false; // logged, and tried again later
		}
	}

	private void recordOrLog(AuditEvent event) {
		this.writeRepeated(event, 1);
	}

	/** Writes a record, with the time and ID of the event if it comes from another place. */
	private void write(AuditEvent event, int count, Instant time, String ref) throws IOException {
		final var now = this.clock.instant().truncatedTo(ChronoUnit.MILLIS);
		final var o = new JsonObject();
		o.addProperty("time", (time == null ? now : time).toString());
		if (time != null) {
			o.addProperty("recorded", now.toString());
		}
		o.addProperty("type", event.type().name());
		add(o, "actor", event.actor());
		add(o, "site", this.siteOf(event.edgeId()));
		add(o, "edge", event.edgeId());
		add(o, "component", event.component());
		add(o, "operation", event.operation());
		add(o, "subject", event.subject());
		o.addProperty("result", event.result().name());
		add(o, "detail", event.detail());
		if (count > 1) {
			o.addProperty("count", count);
		}
		add(o, "ref", ref);
		try {
			this.files.append(o);
			if (this.writeFailed) {
				this.writeFailed = false;
				this.log.info("Audit records can be written again");
			}
		} catch (IOException e) {
			if (!this.writeFailed) {
				this.writeFailed = true;
				this.log.error("ALARM: Audit records cannot be written. Changes are refused until they can: {}",
						e.toString());
			}
			throw e;
		}
	}

	private static void add(JsonObject o, String name, String value) {
		if (value != null) {
			o.addProperty(name, value);
		}
	}

	private String siteOf(String edgeId) {
		return edgeId == null ? null
				: this.directory.getSites().stream().filter(s -> s.edgeId().equals(edgeId)).map(Site::siteId)
						.findFirst().orElse(null);
	}

	/*
	 * Copies from the directory and Keycloak
	 */

	private void readPosition() {
		var json = new JsonObject();
		if (Files.exists(this.positionFile)) {
			try {
				json = JsonParser.parseString(Files.readString(this.positionFile)).getAsJsonObject();
				this.directoryRevision = json.get("directory").getAsLong();
				this.userEvents = Position.from(json.get("userEvents"));
				this.adminEvents = Position.from(json.get("adminEvents"));
				return;
			} catch (IOException | RuntimeException e) {
				this.log.error("{} cannot be read. Older events are recorded a second time", this.positionFile);
			}
		}
		this.directoryRevision = 0;
		this.userEvents = new Position();
		this.adminEvents = new Position();
	}

	private void writePosition() throws IOException {
		final var o = new JsonObject();
		o.addProperty("directory", this.directoryRevision);
		o.add("userEvents", this.userEvents.toJson());
		o.add("adminEvents", this.adminEvents.toJson());
		AuditFiles.replace(this.positionFile, o.toString());
	}

	private void tick() {
		try {
			this.copyDirectory();
			this.repeats.flush(this.clock.instant(), false);
			final var today = LocalDate.now(this.clock);
			if (!today.equals(this.lastCleanup)) {
				for (var name : this.files.deleteOlderThan(this.retentionMonths)) {
					this.recordOrLog(own("delete old records", Result.SUCCEEDED, name));
				}
				this.log.info("Audit reference value: {}", this.files.reference());
				this.lastCleanup = today;
			}
		} catch (IOException | RuntimeException e) {
			this.log.error("The audit store has a problem: {}", e.toString());
		}
	}

	private void copyDirectory() {
		synchronized (this.copyLock) {
			try {
				final var changes = this.directory.getChanges(this.directoryRevision);
				if (changes.isEmpty()) {
					return;
				}
				for (var c : changes) {
					this.write(
							new AuditEvent(Type.DIRECTORY, c.actor(), c.edgeId(), null, c.action(), c.userId(),
									Result.SUCCEEDED, c.role()),
							1, c.time(), "directory " + c.revision());
					this.directoryRevision = c.revision();
				}
				this.writePosition();
			} catch (IOException | OpenemsException e) {
				this.log.warn("Changes of the directory are not recorded yet. Trying again: {}", e.getMessage());
			}
		}
	}

	private void copyKeycloak() {
		try {
			this.copy(this.keycloak::readUserEvents, true);
			this.copy(this.keycloak::readAdminEvents, false);
			if (this.keycloakFailed) {
				this.keycloakFailed = false;
				this.log.info("Logins are recorded again");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException | RuntimeException e) {
			if (!this.keycloakFailed) {
				this.keycloakFailed = true;
				this.log.error("ALARM: Logins are not recorded until Keycloak can be read: {}", e.toString());
			}
		}
	}

	private interface Reader {
		List<Found> read(Position position) throws IOException, InterruptedException;
	}

	private void copy(Reader reader, boolean isUser) throws IOException, InterruptedException {
		// A copy, so that a failure repeats the whole step
		final Position position;
		synchronized (this.copyLock) {
			position = Position.from((isUser ? this.userEvents : this.adminEvents).toJson());
		}
		final var found = reader.read(position);
		if (found.isEmpty()) {
			return;
		}
		for (var f : found) {
			this.write(f.event(), f.count(), f.time(), "keycloak " + f.ref());
		}
		synchronized (this.copyLock) {
			if (isUser) {
				this.userEvents = position;
			} else {
				this.adminEvents = position;
			}
			this.writePosition();
		}
	}
}
