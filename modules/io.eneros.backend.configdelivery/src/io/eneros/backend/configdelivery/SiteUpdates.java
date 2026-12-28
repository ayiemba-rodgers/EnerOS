package io.eneros.backend.configdelivery;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.configdelivery.api.ConfigUpdates.Action;
import io.eneros.backend.directory.api.ConfigSecrets;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.session.Role;
import io.openems.common.types.EdgeConfig;
import io.openems.common.utils.JsonUtils;

/**
 * The updates of one site. They are sent one at a time, in the order they were
 * submitted, and only after Edge has reported its active version on the current
 * connection. Edge decides whether an update is still based on that version.
 *
 * <p>
 * Edge answers the same update ID always with the first result. An update without
 * an answer is therefore sent again after the next report, and is never applied
 * twice.
 */
final class SiteUpdates {

	enum State {
		VALID, DELIVERED, ACTIVE, REJECTED, SUPERSEDED, WITHDRAWN, EXPIRED;

		static State of(JsonObject update) {
			return State.valueOf(update.get("state").getAsString());
		}

		boolean isFinal() {
			return this != VALID && this != DELIVERED;
		}
	}

	static final String STATUS = "enerosConfigStatus";
	static final String UPDATE = "enerosConfigUpdate";
	static final String EXPORT = "enerosExportSnapshot";
	static final String MAKE_TEMPLATE = "enerosMakeTemplate";
	static final String SUBMIT = "enerosSubmitConfigUpdate";
	static final String WITHDRAW = "enerosWithdrawConfigUpdate";

	/** Number of ended updates that are kept. */
	static final int KEEP_UPDATES = 1000;
	/** Number of versions that are kept. Edge itself keeps the last 1000. */
	static final int KEEP_VERSIONS = 5000;
	static final int MAX_WAITING = 50;
	private static final int MAX_TRIES = 3;

	private final Logger log = LoggerFactory.getLogger(SiteUpdates.class);
	private final String edgeId;
	private final SiteFiles files;
	private final EdgeLink edge;
	private final Predicate<String> mayConfigure;
	private final AuditLog audit;
	private final Clock clock;
	private final Duration limit;

	/** By update ID, the oldest first. The objects are never changed, only replaced. */
	private final Map<String, JsonObject> updates = new LinkedHashMap<>();
	private final Map<String, JsonObject> versions = new LinkedHashMap<>();
	/** The content of updates that are only for a site that is online. It is never written to disk. */
	private final Map<String, JsonObject> notStored = new HashMap<>();
	/** How often an update was sent without an answer. */
	private final Map<String, Integer> tries = new HashMap<>();
	private JsonObject report;
	/** The password settings of each component type, or null until Edge connects. */
	private JsonObject types;
	private int nextNumber;
	/** The connection on which Edge has reported, or null. */
	private Object reportedOn;
	private boolean isReportOld;
	/** True while Edge has not checked its configuration yet, shortly after its start. */
	private boolean areFaultsOpen;
	private String lastProblem;
	/** How often in a row Edge left out a component without having deleted it. */
	private int incompleteReports;

	SiteUpdates(String edgeId, Path folder, EdgeLink edge, Predicate<String> mayConfigure, AuditLog audit, Clock clock,
			Duration limit) throws IOException {
		this.edgeId = edgeId;
		this.files = new SiteFiles(folder);
		this.edge = edge;
		this.mayConfigure = mayConfigure;
		this.audit = audit;
		this.clock = clock;
		this.limit = limit;
		this.files.readUpdates().forEach(u -> this.updates.put(id(u), u));
		this.nextNumber = this.files.nextNumber();
		this.files.readVersions().forEach(v -> this.versions.put(v.get("id").getAsString(), v));
		this.report = this.files.readReport();
	}

	private static String id(JsonObject update) {
		return update.get("updateId").getAsString();
	}

	private static String text(JsonObject object, String name) {
		return object.has(name) && object.get(name).isJsonPrimitive() ? object.get(name).getAsString() : null;
	}

	// ---- requests of users ----

	synchronized JsonObject submit(String userId, String userName, JsonObject params) throws OpenemsNamedException {
		final var id = UUID.randomUUID().toString();
		final Operations operations;
		final String basedOn;
		try {
			basedOn = basedOn(params);
			operations = Operations.from(JsonUtils.getSubElement(params, "operations"), this.types());
			if (operations.secret() != null && this.edge.connection() == null) {
				throw new OpenemsException(
						operations.secret() + ". Such an update can only be sent while the site is online");
			}
			this.refuseIfTooMany();
		} catch (OpenemsNamedException | RuntimeException e) {
			return this.invalid(userId, SUBMIT, e);
		}
		final var content = new JsonObject();
		content.add("operations", operations.all());
		return this.add(userId, userName, SUBMIT, null, id, basedOn, operations.secret() == null ? null : content,
				update -> {
					update.addProperty("holdsSecret", operations.secret() != null);
					update.add("operations", operations.withoutSecret());
				});
	}

	/** The request to Backend and to Edge have the same name. */
	private static String method(Action action) {
		return switch (action) {
		case RESTORE_SNAPSHOT -> "enerosRestoreSnapshot";
		case LOAD_TEMPLATE -> "enerosLoadTemplate";
		case ENTER_SECRETS -> "enerosEnterSecrets";
		case RELEASE_CONTROLLERS -> "enerosReleaseControllers";
		};
	}

	synchronized JsonObject submit(Action action, String userId, String userName, JsonObject params)
			throws OpenemsNamedException {
		final var method = method(action);
		final JsonObject content;
		final String basedOn;
		try {
			basedOn = basedOn(params);
			content = switch (action) {
			case RESTORE_SNAPSHOT -> SnapshotCheck.restore(params, this.edgeId);
			case LOAD_TEMPLATE -> SnapshotCheck.load(params);
			case ENTER_SECRETS -> SnapshotCheck.secrets(params);
			case RELEASE_CONTROLLERS -> new JsonObject();
			};
			if (this.edge.connection() == null) {
				throw new OpenemsException("This is only possible while the site is online");
			}
			this.refuseIfTooMany();
		} catch (OpenemsNamedException | RuntimeException e) {
			return this.invalid(userId, method, e);
		}
		final var detail = switch (action) {
		case RESTORE_SNAPSHOT -> content.getAsJsonObject("snapshot").get("version").getAsString();
		case LOAD_TEMPLATE -> content.getAsJsonObject("template").get("version").getAsString();
		case ENTER_SECRETS -> SnapshotCheck.names(content);
		case RELEASE_CONTROLLERS -> null;
		};
		return this.add(userId, userName, method, detail, UUID.randomUUID().toString(), basedOn, content, update -> {
			update.addProperty("method", method);
			if (detail != null) {
				update.addProperty(switch (action) {
				case LOAD_TEMPLATE -> "templateVersion";
				case ENTER_SECRETS -> "secrets";
				default -> "snapshotVersion";
				}, detail);
			}
			update.addProperty("holdsSecret", action == Action.ENTER_SECRETS);
			update.add("operations", new JsonArray());
		});
	}

	JsonObject exportSnapshot(String userId, String userName) throws OpenemsNamedException {
		final var result = this.export(userId, userName, EXPORT, "snapshot", new JsonObject());
		result.getAsJsonObject("snapshot").addProperty("edgeId", this.edgeId);
		return result;
	}

	JsonObject makeTemplate(String userId, String userName, JsonObject params) throws OpenemsNamedException {
		return this.export(userId, userName, MAKE_TEMPLATE, "template", SnapshotCheck.marks(params));
	}

	private JsonObject export(String userId, String userName, String method, String name, JsonObject params)
			throws OpenemsNamedException {
		if (this.edge.connection() == null) {
			throw new OpenemsException("The configuration can only be exported while the site is online");
		}
		this.audit.record(this.event(userId, method, null, Result.STARTED, null));
		try {
			final var result = this.edge.ask(userId, userName == null ? userId : userName, Role.INSTALLER, method, params);
			final var export = JsonUtils.getAsJsonObject(result, name);
			SnapshotCheck.refuseSecrets(export); // Edge has done this too
			this.record(userId, method, null, Result.SUCCEEDED, JsonUtils.getAsString(export, "version"));
			return result;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new OpenemsException("Backend stops");
		} catch (Exception e) {
			this.record(userId, method, null, Result.FAILED, null);
			throw new OpenemsException(message(e));
		}
	}

	private static String basedOn(JsonObject params) throws OpenemsNamedException {
		final var result = JsonUtils.getAsString(params, "basedOn");
		if (!result.matches("[A-Za-z0-9-]{1,64}")) {
			throw new OpenemsException("The update does not name the version it is based on");
		}
		return result;
	}

	private void refuseIfTooMany() throws OpenemsException {
		if (this.updates.values().stream().filter(u -> !State.of(u).isFinal()).count() >= MAX_WAITING) {
			throw new OpenemsException("Too many updates are waiting for this site");
		}
	}

	private JsonObject invalid(String userId, String method, Exception e) {
		this.record(userId, method, null, Result.FAILED, "INVALID");
		final var result = new JsonObject();
		result.addProperty("state", "INVALID");
		result.addProperty("reason", e instanceof OpenemsNamedException ? e.getMessage() : "The update cannot be read");
		return result;
	}

	/**
	 * Stores an update.
	 *
	 * @param content what is only kept in memory, or null if the update can wait on disk
	 */
	private JsonObject add(String userId, String userName, String method, String detail, String id, String basedOn,
			JsonObject content, Consumer<JsonObject> more) throws OpenemsNamedException {
		this.audit.record(this.event(userId, method, id, Result.STARTED, detail));
		final var update = new JsonObject();
		update.addProperty("updateId", id);
		update.addProperty("number", this.nextNumber);
		update.addProperty("state", State.VALID.name());
		update.addProperty("author", userId);
		update.addProperty("authorName", userName == null ? userId : userName);
		update.addProperty("submittedAt", this.now());
		update.addProperty("basedOn", basedOn);
		update.addProperty("onlyOnline", content != null);
		more.accept(update);
		try {
			this.files.write(update);
		} catch (IOException e) {
			this.record(userId, method, id, Result.FAILED, "NOT_STORED");
			this.log.error("[{}] An update cannot be stored: {}", this.edgeId, e.toString());
			throw new OpenemsException("The update cannot be stored. It is not sent");
		}
		this.nextNumber++;
		this.updates.put(id, update);
		if (content != null) {
			this.notStored.put(id, content);
		}
		this.log.info("[{}] Update {} of user [{}] is waiting", this.edgeId, id, userId);
		return update.deepCopy();
	}

	synchronized JsonObject withdraw(String userId, JsonObject params) throws OpenemsNamedException {
		final var update = this.updates.get(JsonUtils.getAsString(params, "updateId"));
		if (update == null) {
			throw new OpenemsException("The update does not exist");
		}
		if (State.of(update) != State.VALID) {
			throw new OpenemsException("The update was already sent or has ended. It cannot be withdrawn");
		}
		this.audit.record(event(userId, WITHDRAW, id(update), Result.STARTED, null));
		try {
			final var result = this.end(update, State.WITHDRAWN, "Withdrawn", u -> u.addProperty("withdrawnBy", userId));
			this.record(userId, WITHDRAW, id(update), Result.SUCCEEDED, null);
			return result.deepCopy();
		} catch (IOException e) {
			this.record(userId, WITHDRAW, id(update), Result.FAILED, "NOT_STORED");
			throw new OpenemsException("The withdrawal cannot be stored. The update is still waiting");
		}
	}

	synchronized JsonObject getUpdates(int limit) {
		final var list = new JsonArray();
		final var all = new ArrayList<>(this.updates.values());
		all.reversed().stream().limit(limit).forEach(u -> list.add(u.deepCopy()));
		final var result = new JsonObject();
		result.addProperty("isOnline", this.edge.connection() != null);
		result.add("updates", list);
		return result;
	}

	synchronized JsonObject getConfiguration(String since) throws OpenemsException {
		if (this.report == null) {
			throw new OpenemsException("The site has not reported its configuration yet");
		}
		final var connection = this.edge.connection();
		final var result = new JsonObject();
		result.addProperty("isOnline", connection != null);
		// False: Edge can already have a newer version
		result.addProperty("isCurrent", connection != null && connection == this.reportedOn && !this.isReportOld);
		for (var name : List.of("activeVersion", "reportedAt", "components")) {
			result.add(name, this.report.get(name).deepCopy());
		}
		if (this.report.has("unfinishedRestore")) {
			result.add("unfinishedRestore", this.report.get("unfinishedRestore").deepCopy());
		}
		if (this.report.has("faults")) {
			result.add("faults", this.report.get("faults").deepCopy());
		}
		result.addProperty("faultsKnown", this.report.has("faults"));
		final var list = new JsonArray();
		var isAfter = since == null;
		for (var version : this.versions.entrySet()) {
			if (isAfter) {
				list.add(version.getValue().deepCopy());
			}
			isAfter |= version.getKey().equals(since);
		}
		result.addProperty("versionKnown", isAfter);
		result.add("versions", list);
		return result;
	}

	// ---- component types ----

	/** Remembers which settings of each component type hold a password. */
	void setTypes(EdgeConfig config) {
		final var types = new JsonObject();
		config.getFactories().forEach((type, factory) -> {
			final var names = new JsonArray();
			for (var property : factory.getProperties()) {
				if (property.isPassword()) {
					names.add(property.getId().toLowerCase());
				}
			}
			types.add(type, names);
		});
		synchronized (this) {
			this.isReportOld = true; // Edge sends its configuration after each change
			if (types.isEmpty()) {
				return;
			}
			final var next = this.report == null ? new JsonObject() : this.report.deepCopy();
			next.add("types", types);
			this.types = types;
			if (this.report != null && !next.equals(this.report)) {
				try {
					this.files.writeReport(next);
					this.report = next;
				} catch (IOException e) {
					this.problem("The report of Edge cannot be stored: " + e);
				}
			}
		}
	}

	private Operations.Types types() {
		final var types = this.types != null ? this.types
				: this.report != null && this.report.has("types") ? this.report.getAsJsonObject("types")
						: new JsonObject();
		final var components = this.report == null ? new JsonObject() : this.report.getAsJsonObject("components");
		return new Operations.Types() {
			@Override
			public String ofComponent(String componentId) {
				return components.get(componentId) instanceof JsonObject c ? text(c, "factoryId") : null;
			}

			@Override
			public Optional<Set<String>> passwordsOf(String type) {
				return types.get(type) instanceof JsonArray names
						? Optional.of(StreamSupport.stream(names.spliterator(), false).map(n -> n.getAsString())
								.collect(Collectors.toUnmodifiableSet()))
						: Optional.empty();
			}
		};
	}

	// ---- delivery ----

	/** Returns true if there is something to do for {@link #work()}. */
	synchronized boolean hasWork() {
		final var connection = this.edge.connection();
		return connection != this.reportedOn || connection != null && (this.isReportOld || this.areFaultsOpen)
				|| this.updates.values().stream().anyMatch(u -> !State.of(u).isFinal());
	}

	/**
	 * Does everything that can be done now. Called by one thread at a time.
	 *
	 * @throws InterruptedException if Backend stops
	 */
	void work() throws InterruptedException {
		try {
			this.endOldUpdates();
			final var connection = this.edge.connection();
			if (connection == null) {
				this.siteIsOffline();
				return;
			}
			if (this.needsReport(connection) && !this.readReport(connection)) {
				return;
			}
			for (var next = this.takeNext(); next != null; next = this.takeNext()) {
				// The report after each update shows the version that the next one can be based on
				if (!this.send(next) || !this.readReport(connection)) {
					return;
				}
			}
			this.lastProblem = null;
		} catch (IOException e) {
			this.problem("The updates cannot be stored, so none is sent: " + e);
		}
	}

	private synchronized boolean needsReport(Object connection) {
		return this.isReportOld || connection != this.reportedOn
				|| this.areFaultsOpen;
	}

	private synchronized void siteIsOffline() throws IOException {
		this.reportedOn = null;
		for (var id : List.copyOf(this.notStored.keySet())) {
			final var update = this.updates.get(id);
			if (State.of(update) == State.VALID) {
				this.end(update, State.REJECTED,
						"The site went offline before the update was sent, and it is not kept for later", null);
			}
		}
	}

	/** Edge does not get an update that has waited for too long. */
	private synchronized void endOldUpdates() throws IOException {
		for (var update : List.copyOf(this.updates.values())) {
			if (State.of(update) == State.VALID && this.isTooOld(update)) {
				this.expire(update);
			}
		}
	}

	private boolean isTooOld(JsonObject update) {
		return Instant.parse(update.get("submittedAt").getAsString()).plus(this.limit).isBefore(this.clock.instant());
	}

	private void expire(JsonObject update) throws IOException {
		this.end(update, State.EXPIRED, "The site did not take the update within " + this.limit.toDays() + " days", null);
	}

	/** Asks Edge for its active version and configuration. */
	private boolean readReport(Object connection) throws InterruptedException, IOException {
		final String known;
		synchronized (this) {
			this.isReportOld = false; // a change from now on needs another report
			this.reportedOn = null; // the last report is not current until the new one is here
			known = this.report == null ? null : text(this.report, "activeVersion");
		}
		final JsonObject answer;
		final List<JsonObject> reported;
		final String active;
		try {
			var a = this.askStatus(known);
			if (!a.get("versionKnown").getAsBoolean()) {
				a = this.askStatus(null); // for example after a gateway was replaced
			}
			answer = a;
			active = answer.get("activeVersion").getAsString();
			answer.getAsJsonObject("components").size();
			reported = StreamSupport.stream(answer.getAsJsonArray("versions").spliterator(), false)
					.map(v -> v.getAsJsonObject()).toList();
			reported.forEach(v -> v.get("id").getAsString());
		} catch (InterruptedException e) {
			throw e;
		} catch (Exception e) {
			this.problem("Edge does not report its configuration, so no update is sent: " + message(e));
			return false;
		}
		synchronized (this) {
			final var missing = this.missingComponents(answer, reported);
			if (!missing.isEmpty() && this.incompleteReports < MAX_TRIES) {
				this.incompleteReports++;
				this.problem("Edge left out " + missing + " in its report, without having deleted it. It is asked again");
				return false;
			}
			this.incompleteReports = 0;
			final var added = reported.stream().filter(v -> !this.versions.containsKey(v.get("id").getAsString()))
					.toList();
			this.files.addVersions(added);
			added.forEach(v -> this.versions.put(v.get("id").getAsString(), v));
			if (this.versions.size() > KEEP_VERSIONS + KEEP_VERSIONS / 10) {
				final var ids = List.copyOf(this.versions.keySet());
				ids.subList(0, ids.size() - KEEP_VERSIONS).forEach(this.versions::remove);
				this.files.replaceVersions(List.copyOf(this.versions.values()));
			}
			final var next = new JsonObject();
			next.addProperty("activeVersion", active);
			next.addProperty("reportedAt", this.now());
			// Edge hides its secrets already. This is a second check before they reach the disk
			final var components = new HashMap<String, JsonElement>();
			components.put("components", answer.get("components"));
			ConfigSecrets.hide(components);
			next.add("components", components.get("components"));
			if (answer.get("unfinishedRestore") instanceof JsonObject unfinished) {
				next.add("unfinishedRestore", unfinished);
			}
			if (answer.get("faults") instanceof JsonArray faults) {
				next.add("faults", faults);
			}
			final var types = this.types != null ? this.types : this.report == null ? null : this.report.get("types");
			if (types != null) {
				next.add("types", types);
			}
			this.files.writeReport(next);
			this.report = next;
			this.reportedOn = connection;
			this.areFaultsOpen = answer.has("faultsKnown") && !answer.get("faultsKnown").getAsBoolean();
			this.findApplied(reported);
		}
		return true;
	}

	/**
	 * Finds components of the last report that are missing in the new one, although
	 * no version deleted them. This was seen shortly after a cut connection. After
	 * some tries the report is taken as it is, so that a site is never blocked.
	 */
	private Set<String> missingComponents(JsonObject answer, List<JsonObject> reported) {
		if (this.report == null || reported.stream().anyMatch(v -> v.has("changesKnown"))
				|| !this.versions.containsKey(text(this.report, "activeVersion"))) {
			return Set.of();
		}
		final var result = new TreeSet<>(this.report.getAsJsonObject("components").keySet());
		result.removeAll(answer.getAsJsonObject("components").keySet());
		for (var version : reported) {
			if (version.get("changes") instanceof JsonArray changes) {
				for (var change : changes) {
					if ("deleted".equals(text(change.getAsJsonObject(), "change"))) {
						result.remove(text(change.getAsJsonObject(), "component"));
					}
				}
			}
		}
		return result;
	}

	private JsonObject askStatus(String since) throws Exception {
		final var params = new JsonObject();
		if (since != null) {
			params.addProperty("since", since);
		}
		return this.edge.ask("backend", "EnerOS Backend", Role.INSTALLER, STATUS, params);
	}

	/**
	 * Edge names the update in the version that it made. This gives the real result
	 * if the answer was lost, or if Backend was restored from an older backup.
	 */
	private void findApplied(List<JsonObject> reported) throws IOException {
		for (var version : reported) {
			final var update = this.updates.get(text(version, "updateId"));
			if (update != null && State.of(update) != State.ACTIVE) {
				this.end(update, State.ACTIVE, null, u -> u.add("version", version.get("id")));
			}
		}
	}

	private record Next(JsonObject update, JsonObject content) {
	}

	/** Marks the oldest open update as sent, before it is sent. */
	private synchronized Next takeNext() throws IOException {
		for (var update : List.copyOf(this.updates.values())) {
			final var state = State.of(update);
			if (state.isFinal()) {
				continue;
			}
			final var id = id(update);
			final var onlyOnline = isOnlyOnline(update);
			if (!this.mayConfigure.test(update.get("author").getAsString())) {
				this.end(update, State.WITHDRAWN, "The author no longer has the Commissioning Engineer role", null);
			} else if (this.isTooOld(update)) {
				this.expire(update);
			} else if (state == State.DELIVERED && (onlyOnline || this.tries.getOrDefault(id, 0) >= MAX_TRIES)) {
				// The report that was just read does not show it as applied
				this.end(update, State.REJECTED, "Edge did not confirm the update, and has not applied it", null);
			} else if (onlyOnline && !this.notStored.containsKey(id)) {
				this.end(update, State.REJECTED,
						"Backend was restarted before the update was sent, and it is not kept for later", null);
			} else {
				final var content = onlyOnline ? this.notStored.get(id) : new JsonObject();
				if (!onlyOnline) {
					content.add("operations", update.get("operations"));
				}
				return new Next(state == State.DELIVERED ? update : this.change(update, u -> {
					u.addProperty("state", State.DELIVERED.name());
					u.addProperty("sentAt", this.now());
				}), content);
			}
		}
		return null;
	}

	/** Returns false if there was no answer. */
	private boolean send(Next next) throws InterruptedException, IOException {
		final var update = next.update;
		final var id = id(update);
		final var params = next.content.deepCopy();
		params.addProperty("updateId", id);
		params.add("basedOn", update.get("basedOn"));
		final JsonObject answer;
		final State state;
		try {
			answer = this.edge.ask(update.get("author").getAsString(), update.get("authorName").getAsString(),
					Role.ADMIN, update.has("method") ? update.get("method").getAsString() : UPDATE, params);
			state = State.of(answer);
			if (state != State.ACTIVE && state != State.REJECTED && state != State.SUPERSEDED) {
				throw new OpenemsException("Unknown state " + state);
			}
		} catch (InterruptedException e) {
			throw e;
		} catch (Exception e) {
			synchronized (this) {
				this.tries.merge(id, 1, Integer::sum);
				this.notStored.remove(id);
				this.reportedOn = null; // the next report shows if Edge applied it
			}
			// The text can hold a part of the update
			this.problem("Edge did not confirm update " + id
					+ (update.get("holdsSecret").getAsBoolean() ? "" : ": " + message(e)));
			return false;
		}
		// The reason can hold a part of the update in any form
		final var reason = state == State.REJECTED && update.get("holdsSecret").getAsBoolean()
				? "Edge refused the update. The reason is only in the Edge log, because the update holds a secret"
				: text(answer, "reason");
		synchronized (this) {
			this.isReportOld = true; // until the next report, nobody shall take the old version for the current one
			this.end(this.updates.get(id), state, reason, u -> {
				for (var name : state == State.SUPERSEDED ? List.of("activeVersion", "versionKnown", "versions")
						: List.of("version")) {
					if (answer.has(name)) {
						u.add(name, answer.get(name));
					}
				}
			});
		}
		return true;
	}

	/** An update that is never written to disk completely, and never sent again. */
	private static boolean isOnlyOnline(JsonObject update) {
		return update.get(update.has("onlyOnline") ? "onlyOnline" : "holdsSecret").getAsBoolean();
	}

	// ---- state ----

	private String now() {
		return this.clock.instant().truncatedTo(ChronoUnit.MILLIS).toString();
	}

	/** Changes an update. The change applies only after it is on disk. */
	private JsonObject change(JsonObject update, Consumer<JsonObject> change) throws IOException {
		final var next = update.deepCopy();
		change.accept(next);
		this.files.write(next);
		this.updates.put(id(next), next);
		return next;
	}

	private JsonObject end(JsonObject update, State state, String reason, Consumer<JsonObject> more)
			throws IOException {
		final var result = this.change(update, u -> {
			u.addProperty("state", state.name());
			u.addProperty("endedAt", this.now());
			u.remove("reason");
			if (reason != null) {
				u.addProperty("reason", reason);
			}
			if (more != null) {
				more.accept(u);
			}
		});
		final var id = id(update);
		this.notStored.remove(id);
		this.tries.remove(id);
		this.record(update.get("author").getAsString(),
				update.has("method") ? update.get("method").getAsString() : SUBMIT, id,
				state == State.ACTIVE ? Result.SUCCEEDED : Result.FAILED, state.name());
		this.log.info("[{}] Update {}: {}", this.edgeId, id, state);
		this.deleteOldest();
		return result;
	}

	private void deleteOldest() throws IOException {
		final var ended = this.updates.values().stream().filter(u -> State.of(u).isFinal()).toList();
		for (var update : ended.subList(0, Math.max(0, ended.size() - KEEP_UPDATES))) {
			this.files.delete(update);
			this.updates.remove(id(update));
		}
	}

	private AuditEvent event(String userId, String operation, String updateId, Result result, String detail) {
		return new AuditEvent(Type.REQUEST, userId, this.edgeId, null, operation, updateId, result, detail);
	}

	private void record(String userId, String operation, String updateId, Result result, String detail) {
		this.audit.recordRepeated(this.event(userId, operation, updateId, result, detail));
	}

	private static String message(Exception e) {
		final var cause = e instanceof java.util.concurrent.ExecutionException && e.getCause() != null ? e.getCause() : e;
		return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
	}

	private void problem(String text) {
		if (!text.equals(this.lastProblem)) {
			this.log.warn("[{}] {}", this.edgeId, text);
		}
		this.lastProblem = text;
	}
}
