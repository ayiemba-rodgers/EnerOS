package io.eneros.backend.configdelivery;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventHandler;
import org.osgi.service.event.propertytypes.EventTopics;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.configdelivery.api.ConfigUpdates;
import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EnerosRole;
import io.openems.backend.common.edge.EdgeManager;
import io.openems.backend.common.metadata.Edge;
import io.openems.backend.common.metadata.User;
import io.openems.common.event.EventReader;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.base.GenericJsonrpcRequest;
import io.openems.common.jsonrpc.request.ComponentJsonApiRequest;
import io.openems.common.session.Language;
import io.openems.common.session.Role;
import io.openems.common.types.EdgeConfig;

/**
 * Holds the configuration updates of all sites and sends them. Each site has its
 * own {@link SiteUpdates}, so that a slow site does not hold up the others.
 */
@Designate(ocd = Config.class, factory = false)
@Component(name = "EnerOS.ConfigDelivery", immediate = true)
@EventTopics({ Edge.Events.ON_SET_CONFIG, Edge.Events.ON_SET_ONLINE })
public final class ConfigDelivery implements ConfigUpdates, EventHandler {

	private static final String EDGE_COMPONENT = "_enerosConfig";
	private static final int INTERVAL = 10;
	/** OpenEMS sets no time limit for an answer. */
	private static final int ANSWER_WITHIN = 120;

	private static final class Worker {
		private final SiteUpdates site;
		private boolean isRunning;
		private boolean isAskedAgain;

		private Worker(SiteUpdates site) {
			this.site = site;
		}
	}

	private final Logger log = LoggerFactory.getLogger(ConfigDelivery.class);
	private final Directory directory;
	private final AuditLog audit;
	private final Path folder;
	private final Duration limit;
	private final Map<String, Duration> limitOfSite;
	private final Map<String, Worker> workers = new ConcurrentHashMap<>();
	private final ExecutorService executor = Executors
			.newThreadPerTaskExecutor(Thread.ofVirtual().name("EnerOS.ConfigDelivery-", 0).factory());
	private final ScheduledExecutorService timer = Executors
			.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("EnerOS.ConfigDelivery").factory());

	/** Optional, because OpenEMS can restart it. */
	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	private volatile EdgeManager edgeManager;

	@Activate
	public ConfigDelivery(Config config, @Reference Directory directory, @Reference AuditLog audit) throws IOException {
		this.directory = directory;
		this.audit = audit;
		this.folder = folder(config.path());
		try {
			this.limit = days(config.waitingDays());
			this.limitOfSite = limits(config.waitingDaysOfSite());
			Files.createFolder(this.folder);
		} catch (IOException | IllegalArgumentException e) {
			this.log.error("Configuration updates cannot be sent: {}", e.toString());
			throw e;
		}
		this.timer.scheduleWithFixedDelay(this::tick, 0, INTERVAL, TimeUnit.SECONDS);
		this.log.info("Configuration updates are held in {} for {} days", this.folder, this.limit.toDays());
	}

	@Deactivate
	void deactivate() {
		this.timer.shutdownNow();
		this.executor.shutdownNow();
	}

	private static Path folder(String path) throws IOException {
		if (!path.isBlank()) {
			return Path.of(path);
		}
		final var data = System.getProperty("openems.data.dir");
		if (data == null || data.isBlank()) {
			throw new IOException("No folder is set for the configuration updates");
		}
		return Path.of(data, "eneros", "configuration");
	}

	private static Duration days(int days) {
		if (days < 1 || days > 365) {
			throw new IllegalArgumentException("The waiting time must be 1 to 365 days");
		}
		return Duration.ofDays(days);
	}

	static Map<String, Duration> limits(String[] settings) {
		final var result = new HashMap<String, Duration>();
		for (var setting : settings) {
			if (setting.isBlank()) {
				continue;
			}
			final var parts = setting.split("=");
			if (parts.length != 2 || !parts[1].strip().matches("[0-9]{1,3}")) {
				throw new IllegalArgumentException("The waiting time of a site must look like 'edge0=14'");
			}
			result.put(parts[0].strip(), days(Integer.parseInt(parts[1].strip())));
		}
		return result;
	}

	// ---- ConfigUpdates ----

	@Override
	public JsonObject submit(String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException {
		final var worker = this.worker(edgeId);
		final var result = worker.site.submit(userId, userName, params);
		this.wake(worker);
		return result;
	}

	@Override
	public JsonObject submit(Action action, String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException {
		final var worker = this.worker(edgeId);
		final var result = worker.site.submit(action, userId, userName, params);
		this.wake(worker);
		return result;
	}

	@Override
	public JsonObject exportSnapshot(String userId, String userName, String edgeId) throws OpenemsNamedException {
		return this.worker(edgeId).site.exportSnapshot(userId, userName);
	}

	@Override
	public JsonObject makeTemplate(String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException {
		return this.worker(edgeId).site.makeTemplate(userId, userName, params);
	}

	@Override
	public JsonObject withdraw(String userId, String edgeId, JsonObject params) throws OpenemsNamedException {
		return this.worker(edgeId).site.withdraw(userId, params);
	}

	@Override
	public JsonObject getUpdates(String edgeId, JsonObject params) throws OpenemsNamedException {
		var limit = 100;
		try {
			if (params.has("limit")) {
				limit = Math.clamp(params.get("limit").getAsInt(), 1, SiteUpdates.KEEP_UPDATES);
			}
		} catch (RuntimeException e) {
			throw new OpenemsException("The limit is not a number");
		}
		return this.worker(edgeId).site.getUpdates(limit);
	}

	@Override
	public JsonObject getConfiguration(String edgeId, JsonObject params) throws OpenemsNamedException {
		return this.worker(edgeId).site.getConfiguration(
				params.has("since") && params.get("since").isJsonPrimitive() ? params.get("since").getAsString() : null);
	}

	// ---- sites ----

	private Worker worker(String edgeId) throws OpenemsException {
		final var existing = this.workers.get(edgeId);
		if (existing != null) {
			return existing;
		}
		synchronized (this.workers) {
			if (this.workers.containsKey(edgeId)) {
				return this.workers.get(edgeId);
			}
			// The Edge-ID becomes the name of a folder. The directory allows only safe ones
			if (this.directory.getAccess(edgeId).isEmpty()) {
				throw new OpenemsException("The Edge-ID is not registered");
			}
			try {
				final var worker = new Worker(new SiteUpdates(edgeId, this.folder.resolve(edgeId), this.link(edgeId),
						user -> this.directory.getRoles(user, edgeId).contains(EnerosRole.COMMISSIONING_ENGINEER),
						this.audit, Clock.systemUTC(), this.limitOfSite.getOrDefault(edgeId, this.limit)));
				this.workers.put(edgeId, worker);
				return worker;
			} catch (IOException e) {
				this.log.error("ALARM: The configuration updates of [{}] cannot be read: {}", edgeId, e.toString());
				throw new OpenemsException("The configuration updates of this site cannot be read");
			}
		}
	}

	private EdgeLink link(String edgeId) {
		return new EdgeLink() {
			@Override
			public Object connection() {
				final var manager = ConfigDelivery.this.edgeManager;
				return manager == null ? null : manager.getEdgeClientForEdgeId(edgeId);
			}

			@Override
			public JsonObject ask(String userId, String userName, Role role, String method, JsonObject params)
					throws Exception {
				final var manager = ConfigDelivery.this.edgeManager;
				if (manager == null) {
					throw new OpenemsException("The connection to the Edges is not running");
				}
				return manager.send(edgeId,
						new User(userId, userName, null, Language.EN, Role.GUEST, false, new JsonObject()), role,
						new ComponentJsonApiRequest(EDGE_COMPONENT, new GenericJsonrpcRequest(method, params)))
						.get(ANSWER_WITHIN, TimeUnit.SECONDS).getResult();
			}
		};
	}

	// ---- work ----

	private void tick() {
		for (var site : this.directory.getSites()) {
			try {
				final var worker = this.worker(site.edgeId());
				if (worker.site.hasWork()) {
					this.wake(worker);
				}
			} catch (OpenemsException | RuntimeException e) {
				this.log.warn("[{}] No update is sent: {}", site.edgeId(), e.toString());
			}
		}
	}

	private void wake(Worker worker) {
		synchronized (worker) {
			if (worker.isRunning) {
				worker.isAskedAgain = true;
				return;
			}
			worker.isRunning = true;
		}
		try {
			this.executor.execute(() -> this.run(worker));
		} catch (RejectedExecutionException e) {
			// Backend stops. The update is on disk
		}
	}

	private void run(Worker worker) {
		while (true) {
			try {
				worker.site.work();
			} catch (InterruptedException e) {
				return; // Backend stops
			} catch (RuntimeException e) {
				this.log.error("Configuration updates cannot be sent", e);
			}
			synchronized (worker) {
				if (!worker.isAskedAgain) {
					worker.isRunning = false;
					return;
				}
				worker.isAskedAgain = false;
			}
		}
	}

	@Override
	public void handleEvent(Event event) {
		final var reader = new EventReader(event);
		final var isConfig = Edge.Events.ON_SET_CONFIG.equals(event.getTopic());
		final var edgeId = isConfig ? ((Edge) reader.getProperty(Edge.Events.OnSetConfig.EDGE)).getId()
				: reader.getString(Edge.Events.OnSetOnline.EDGE_ID);
		try {
			final var worker = this.worker(edgeId);
			if (isConfig) {
				worker.site.setTypes((EdgeConfig) reader.getProperty(Edge.Events.OnSetConfig.CONFIG));
			}
			this.wake(worker);
		} catch (OpenemsException e) {
			// The timer reports this
		}
	}
}
