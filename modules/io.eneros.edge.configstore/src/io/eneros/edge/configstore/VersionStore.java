package io.eneros.edge.configstore;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.apache.felix.cm.PersistenceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import io.eneros.edge.configstore.VersionFiles.State;

/**
 * The configuration store of Edge. Felix passes every change to it before the
 * change takes effect. The configuration files stay where OpenEMS keeps them.
 * This class adds a version for every change, a lock for remote updates, and a
 * journal to undo an update that was cut off. See the Detailed Design Document,
 * section 11.4.
 *
 * <p>
 * Edge cannot control its site without its configuration. A fault in the version
 * files therefore never stops the configuration from loading or from being
 * changed on site. It only stops remote updates, and raises an alarm.
 */
public final class VersionStore implements PersistenceManager {

	/** Number of versions and of update results that are kept. */
	static final int KEEP = 1000;

	/** A remote update that is being applied. */
	static final class Update {
		private final Thread thread = Thread.currentThread();
		private final String id;
		private final String user;
		private final Origin origin;
		/** Each changed file as it was before, or null if it is new. */
		private final Map<String, Dictionary<String, Object>> before = new LinkedHashMap<>();
		/** Files that were deleted on site while this update was applied, with their Component-ID. */
		private final Map<String, String> deletedOnSite = new HashMap<>();
		/** What is left to do after this update, or null if it does not change that. */
		private Pending pending;

		private Update(String id, String user, Origin origin) {
			this.id = id;
			this.user = user;
			this.origin = origin;
		}
	}

	/** The configuration files by PID, with the version and the open restore that belong to them. */
	record Content(String version, Map<String, Dictionary<String, Object>> files, Pending pending) {
	}

	/** Holds the update if it may be applied, and otherwise its result. */
	record Begin(Update update, JsonObject result) {
	}

	/** A change that has no version yet, with the settings after it. */
	private record Change(Origin origin, String user, String updateId, Instant at, JsonArray changes, boolean areKnown,
			Map<String, Map<String, String>> settings) {
	}

	private final Logger log = LoggerFactory.getLogger(VersionStore.class);
	private final PersistenceManager files;
	private final VersionFiles versionFiles;
	private final Map<String, Settings> current = new HashMap<>(); // by PID
	private final Map<String, String> lastChange = new HashMap<>(); // by PID
	private final List<JsonObject> versions = new ArrayList<>();
	private final Map<String, JsonObject> results = new LinkedHashMap<>();
	/** The settings of the last version. */
	private Map<String, Map<String, String>> recorded = new TreeMap<>();
	/** Changes that cannot be recorded because of a fault, the oldest first. */
	private final Deque<Change> waiting = new ArrayDeque<>();
	private Pending pending = Pending.NONE;
	private Update update;
	private String fault;
	private long changedAt = System.nanoTime();

	VersionStore(PersistenceManager files, Path folder) {
		this.files = files;
		this.versionFiles = new VersionFiles(folder);
		String cutOff = null;
		State last = null;
		var isDamaged = false;
		try {
			this.versionFiles.open();
			this.versions.addAll(this.versionFiles.readVersions());
			this.versionFiles.readResults().stream().filter(r -> r.has("updateId"))
					.forEach(r -> this.results.put(r.get("updateId").getAsString(), r));
		} catch (IOException | RuntimeException e) {
			this.fail("The version files cannot be read", e);
		}
		try {
			last = this.versionFiles.readState();
		} catch (IOException e) {
			isDamaged = true;
			this.fail("The state of the last version cannot be read", e);
		}
		try {
			cutOff = this.undoCutOffUpdate(last);
		} catch (IOException | RuntimeException e) {
			this.fail("An unfinished update cannot be undone", e);
			this.dropJournal(); // a later start must not undo newer changes with it
		}
		this.readCurrent();
		this.findChanges(last, isDamaged);
		if (cutOff != null) {
			this.addResult(result(cutOff, "REJECTED", "Edge stopped while it applied the update"));
		}
	}

	// ---- start ----

	/** Returns the ID of the update that was undone, or null. */
	private String undoCutOffUpdate(State last) throws IOException {
		final var journal = this.versionFiles.readJournal();
		if (journal == null) {
			return null;
		}
		// Edge can also stop, or fail to delete the journal, after the update has ended
		final var isFinished = journal.updateId() == null || this.knownResult(journal.updateId()) != null
				|| last != null && isFrom(journal.updateId(), last.version());
		if (!isFinished) {
			for (var file : journal.before().entrySet()) {
				if (file.getValue() == null) {
					this.files.delete(file.getKey());
				} else {
					this.files.store(file.getKey(), file.getValue());
				}
			}
			this.log.warn("Undid the unfinished configuration update {}", journal.updateId());
		}
		this.versionFiles.clearJournal();
		return isFinished ? null : journal.updateId();
	}

	private void readCurrent() {
		try {
			for (Enumeration<?> all = this.files.getDictionaries(); all.hasMoreElements();) {
				final var properties = (Dictionary<?, ?>) all.nextElement();
				if (properties.get("service.pid") instanceof String pid && !Settings.isInternal(pid, properties)) {
					this.current.put(pid, Settings.of(pid, properties));
					this.lastChange.put(pid, lastChange(properties));
				}
			}
		} catch (IOException | RuntimeException e) {
			this.fail("The configuration cannot be read", e);
		}
	}

	/** Finds the changes that were made while Edge was stopped. */
	private void findChanges(State last, boolean isDamaged) {
		if (last != null) {
			this.recorded = last.settings();
			this.pending = last.pending();
			final var id = last.version().get("id").getAsString();
			if (this.versions.isEmpty() || !id.equals(this.active())) {
				// Edge stopped after it wrote the state and before it wrote the history
				this.versions.removeIf(v -> v.get("number").getAsInt() >= last.version().get("number").getAsInt());
				this.versions.add(last.version());
				try {
					this.versionFiles.replaceVersions(this.versions);
				} catch (IOException e) {
					this.fail("The history of versions cannot be written", e);
				}
			}
			this.recordChanges(Origin.FOUND_AT_START, null);
			return;
		}
		if (isDamaged) {
			try {
				this.versionFiles.setStateAside();
			} catch (IOException e) {
				this.fail("The damaged state cannot be moved", e);
			}
		}
		// What changed since the last version is not known. An empty list would hide that.
		final var isFirst = this.versions.isEmpty() && !isDamaged;
		final var changes = isFirst ? Settings.changes(Map.of(), this.settings()) : new JsonArray();
		this.waiting.add(new Change(Origin.FOUND_AT_START, null, null, Instant.now(), changes, isFirst, this.settings()));
		if (this.recordWaiting() && isDamaged) {
			this.log.warn("The state of the last version was damaged. A new version was made from the configuration");
		}
	}

	// ---- versions ----

	/** Returns the identifier of the active version, or null if there is none. */
	synchronized String active() {
		return this.versions.isEmpty() ? null : this.versions.getLast().get("id").getAsString();
	}

	/** Returns why versions cannot be recorded, or null if they can. */
	synchronized String fault() {
		return this.fault;
	}

	/** Returns the age of the last change in milliseconds. */
	synchronized long ageOfLastChange() {
		return (System.nanoTime() - this.changedAt) / 1_000_000;
	}

	/** Records changes that could not be recorded before. */
	synchronized void retry() {
		if (this.fault != null && this.update == null) {
			this.recordChanges(Origin.AUTOMATIC, null);
		}
	}

	/**
	 * Adds the active version and the versions after a given one.
	 *
	 * @param result  the JSON object to add them to
	 * @param version the identifier of the given version, or null for all
	 */
	synchronized void addVersionsSince(JsonObject result, String version) {
		var from = 0;
		var isComplete = version == null;
		for (var i = 0; i < this.versions.size(); i++) {
			if (this.versions.get(i).get("id").getAsString().equals(version)) {
				from = i + 1;
				isComplete = true;
			}
		}
		final var since = new JsonArray();
		if (isComplete) {
			this.versions.subList(from, this.versions.size()).forEach(v -> since.add(v.deepCopy()));
		}
		result.addProperty("activeVersion", this.active());
		// False if the given version is not known, or is too old to be kept
		result.addProperty("versionKnown", isComplete);
		result.add("versions", since);
	}

	private Map<String, Map<String, String>> settings() {
		return Settings.byId(this.current.values());
	}

	/**
	 * Gives a version to what has changed since the last one. During a fault, the
	 * change waits, and gets its own version with its origin and time afterwards.
	 *
	 * @param origin the {@link Origin} of the change
	 * @param user   the user, or null if not known
	 * @return true if nothing is waiting any more
	 */
	private boolean recordChanges(Origin origin, String user) {
		final var settings = this.settings();
		final var changes = Settings.changes(
				this.waiting.isEmpty() ? this.recorded : this.waiting.getLast().settings, settings);
		if (!changes.isEmpty()) {
			this.waiting.add(new Change(origin, user, null, Instant.now(), changes, true, settings));
			if (this.waiting.size() > KEEP) {
				this.waiting.removeFirst(); // older versions would not be kept either
			}
		}
		return this.recordWaiting();
	}

	private boolean recordWaiting() {
		if (this.waiting.isEmpty()) {
			return this.fault == null || this.clearFault();
		}
		try {
			while (!this.waiting.isEmpty()) {
				this.add(this.waiting.getFirst());
				this.waiting.removeFirst();
			}
			return true;
		} catch (IOException e) {
			this.fail("A configuration change cannot be recorded", e);
			return false;
		}
	}

	private boolean clearFault() {
		try {
			this.versionFiles.open();
			this.versionFiles.writeState(new State(this.versions.getLast(), this.recorded, this.pending));
			this.versionFiles.replaceVersions(this.versions);
			this.versionFiles.clearJournal();
			this.fault = null;
			return true;
		} catch (IOException e) {
			this.fail("The version files cannot be written", e);
			return false;
		}
	}

	private void add(Change change) throws IOException {
		final var number = this.versions.isEmpty() ? 1 : this.versions.getLast().get("number").getAsInt() + 1;
		final var version = new JsonObject();
		// The random part tells two histories apart, for example after a gateway was replaced
		version.addProperty("id", number + "-" + UUID.randomUUID().toString().substring(0, 8));
		version.addProperty("number", number);
		version.addProperty("basedOn", this.active());
		version.addProperty("origin", change.origin.name());
		version.addProperty("at", change.at.toString());
		version.addProperty("by", change.user == null ? "not recorded" : change.user);
		if (change.updateId != null) {
			version.addProperty("updateId", change.updateId);
		}
		version.add("changes", change.changes);
		if (!change.areKnown) {
			version.addProperty("changesKnown", false);
		}

		this.versionFiles.open();
		this.versionFiles.writeState(new State(version, change.settings, this.pending)); // from here on, the version is active
		this.recorded = change.settings;
		this.versions.add(version);
		this.fault = null;
		this.log.info("Configuration version {}: {}", version.get("id").getAsString(), version);
		try {
			if (this.versions.size() > KEEP + KEEP / 10) {
				this.versions.subList(0, this.versions.size() - KEEP).clear();
				this.versionFiles.replaceVersions(this.versions);
			} else {
				this.versionFiles.addVersion(version);
			}
		} catch (IOException e) {
			this.fail("The history of versions cannot be written", e); // the state holds this version
		}
	}

	private void fail(String what, Exception e) {
		final var text = what + ": " + e;
		if (!text.equals(this.fault)) {
			this.log.error("ALARM: {}. Remote configuration updates are refused", text);
		}
		this.fault = text;
	}

	// ---- updates ----

	/**
	 * Compares the version and closes the store to all other changes, as one step.
	 *
	 * @param id      the update ID
	 * @param user    the user who sent the update
	 * @param basedOn the version that the update is based on
	 * @param origin  the {@link Origin}
	 * @return the update, or its result if it is not applied
	 * @throws InterruptedException if Edge stops
	 */
	synchronized Begin begin(String id, String user, String basedOn, Origin origin) throws InterruptedException {
		while (this.update != null) {
			this.wait(); // one update at a time
		}
		final var known = this.knownResult(id);
		if (known != null) {
			return new Begin(null, known);
		}
		if (!this.recordChanges(Origin.AUTOMATIC, null)) {
			// Not kept as the result, because the update can be applied once the fault is gone
			return new Begin(null, result(id, "REJECTED", "Edge cannot record versions now"));
		}
		if (!basedOn.equals(this.active())) {
			return new Begin(null,
					this.addResult(result(id, "SUPERSEDED", "The version it is based on is no longer active")));
		}
		try {
			this.versionFiles.startJournal(id);
		} catch (IOException e) {
			this.fail("The journal cannot be written", e);
			return new Begin(null, result(id, "REJECTED", "Edge cannot record versions now"));
		}
		this.update = new Update(id, user, origin);
		return new Begin(this.update, null);
	}

	private static boolean isFrom(String updateId, JsonObject version) {
		return version.has("updateId") && version.get("updateId").getAsString().equals(updateId);
	}

	private JsonObject knownResult(String id) {
		final var result = this.results.get(id);
		if (result != null) {
			return result.deepCopy();
		}
		// Edge stopped after it applied the update and before it wrote the result
		return this.versions.stream()
				.filter(v -> isFrom(id, v)).findFirst().map(v -> {
					final var active = result(id, "ACTIVE", null);
					active.addProperty("version", v.get("id").getAsString());
					return active;
				}).orElse(null);
	}

	/**
	 * Reads the configuration together with its version.
	 *
	 * @return the {@link Content}
	 * @throws IOException          if it cannot be read, or if it has no version
	 * @throws InterruptedException if Edge stops
	 */
	synchronized Content read() throws IOException, InterruptedException {
		while (this.update != null && this.update.thread != Thread.currentThread()) {
			this.wait(); // never half of an update
		}
		if (this.fault != null) {
			throw new IOException("Edge cannot record versions now");
		}
		return new Content(this.active(), this.readFiles(), this.pending);
	}

	/** Returns what is left to do after a restore, or null if nothing is. */
	synchronized JsonObject unfinishedRestore() throws IOException {
		return this.pending.items().isEmpty() ? null : this.pending.describe(this.pending.open(this.readFiles()));
	}

	@SuppressWarnings("unchecked")
	private Map<String, Dictionary<String, Object>> readFiles() throws IOException {
		final var result = new TreeMap<String, Dictionary<String, Object>>();
		for (var pid : this.current.keySet()) {
			result.put(pid, (Dictionary<String, Object>) this.files.load(pid));
		}
		return result;
	}

	/** Sets what is left to do after the update. It applies only if the update does. */
	synchronized void setPending(Pending pending) {
		this.update.pending = pending;
	}

	/** Returns true if someone on site deleted a file while the update is applied. */
	synchronized boolean isOvertaken() {
		return !this.update.deletedOnSite.isEmpty();
	}

	/**
	 * Makes the update the active version.
	 *
	 * @return the result, or null if a delete on site came first
	 * @throws IOException if the version cannot be recorded
	 */
	synchronized JsonObject commit() throws IOException {
		if (this.isOvertaken()) {
			return null;
		}
		final var settings = this.settings();
		final var changes = Settings.changes(this.recorded, settings);
		// A restore always gets a version, because it also changes what is left to do
		if (!changes.isEmpty() || this.update.pending != null) {
			final var before = this.pending;
			if (this.update.pending != null) {
				this.pending = this.update.pending;
			}
			try {
				this.add(new Change(this.update.origin, this.update.user, this.update.id, Instant.now(), changes, true,
						settings));
			} catch (IOException e) {
				this.pending = before;
				throw e;
			}
		}
		final var result = result(this.update.id, "ACTIVE",
				changes.isEmpty() && this.update.pending == null ? "It changed nothing" : null);
		result.addProperty("version", this.active());
		this.end(result);
		return result;
	}

	/** Returns the files to undo, the last change first. A delete on site is kept. */
	synchronized List<Map.Entry<String, Dictionary<String, Object>>> toUndo() {
		this.update.pending = null; // the files go back to a state that fits the old one
		final var result = new ArrayList<Map.Entry<String, Dictionary<String, Object>>>();
		this.update.before.forEach((pid, before) -> {
			if (!this.update.deletedOnSite.containsKey(pid)) {
				result.add(new SimpleEntry<>(pid, before));
			}
		});
		Collections.reverse(result);
		return result;
	}

	/**
	 * Ends an update that was undone.
	 *
	 * @param reason why the update failed
	 * @return the result
	 */
	synchronized JsonObject cancel(String reason) {
		final var isOvertaken = this.isOvertaken();
		// A create that failed leaves an empty file of Felix
		for (var file : this.update.before.entrySet()) {
			if (file.getValue() == null && !this.current.containsKey(file.getKey())) {
				try {
					this.files.delete(file.getKey());
				} catch (IOException e) {
					this.log.warn("An empty configuration file cannot be deleted: {}", e.toString());
				}
			}
		}
		final var isUndone = Settings.changes(this.recorded, this.settings()).asList().stream()
				.map(c -> c.getAsJsonObject()).allMatch(c -> c.get("change").getAsString().equals("deleted")
						&& this.update.deletedOnSite.containsValue(c.get("component").getAsString()));
		if (!isUndone) {
			this.log.error("ALARM: The configuration update {} could not be undone completely", this.update.id);
		}
		this.recordChanges(isOvertaken ? Origin.ON_SITE : Origin.AUTOMATIC, null);
		final var result = isOvertaken
				? result(this.update.id, "SUPERSEDED", "A component was deleted on site at the same time")
				: result(this.update.id, "REJECTED", reason);
		this.end(result);
		return result;
	}

	private void end(JsonObject result) {
		this.addResult(result);
		this.update = null;
		this.dropJournal();
		this.notifyAll();
	}

	private void dropJournal() {
		try {
			this.versionFiles.clearJournal();
		} catch (IOException e) {
			this.fail("The journal cannot be deleted", e);
		}
	}

	private JsonObject addResult(JsonObject result) {
		this.results.put(result.get("updateId").getAsString(), result);
		try {
			if (this.results.size() > KEEP + KEEP / 10) {
				final var kept = List.copyOf(this.results.values()).subList(this.results.size() - KEEP,
						this.results.size());
				this.results.clear();
				kept.forEach(r -> this.results.put(r.get("updateId").getAsString(), r));
				this.versionFiles.replaceResults(kept);
			} else {
				this.versionFiles.addResult(result);
			}
		} catch (IOException e) {
			this.fail("The result of an update cannot be written", e);
		}
		this.log.info("Configuration update: {}", result);
		return result.deepCopy();
	}

	private static JsonObject result(String id, String state, String reason) {
		final var result = new JsonObject();
		result.addProperty("updateId", id);
		result.addProperty("state", state);
		if (reason != null) {
			result.addProperty("reason", reason);
		}
		return result;
	}

	// ---- store ----

	@Override
	@SuppressWarnings("rawtypes")
	public synchronized void store(String pid, Dictionary properties) throws IOException {
		if (Settings.isInternal(pid, properties)) {
			if (this.update != null && this.update.thread == Thread.currentThread() && !this.files.exists(pid)
					&& properties.get("_felix_.cm.newConfiguration") != null) {
				this.remember(pid); // Felix first stores an empty file for a new component
			}
			this.files.store(pid, properties);
			return;
		}
		final var now = Settings.of(pid, properties);
		final var change = lastChange(properties);
		if (now.equals(this.current.get(pid))) {
			this.files.store(pid, properties); // no setting changes
			this.lastChange.put(pid, change);
			return;
		}
		this.check(now.id());
		final var missing = (this.update != null && this.update.pending != null ? this.update.pending : this.pending)
				.missingFor(pid, properties);
		if (!missing.isEmpty()) {
			this.log.warn("Refused to switch on {}, because it needs {}", now.id(), missing);
			throw new IOException("Enter the missing secrets of " + now.id() + " first: " + missing);
		}
		this.remember(pid);
		this.files.store(pid, properties);
		this.current.put(pid, now);
		this.changedAt = System.nanoTime();
		final var isNewChange = !Objects.equals(change, this.lastChange.put(pid, change));
		if (this.update == null) {
			final var source = Origin.ofThisThread();
			this.recordChanges(source.origin(),
					(source.namesUser() || isNewChange) && properties.get("_lastChangeBy") instanceof String user ? user
							: null);
		}
	}

	@Override
	public synchronized void delete(String pid) throws IOException {
		if (!this.current.containsKey(pid)) {
			this.files.delete(pid);
			return;
		}
		// Felix has already dropped the entry, so a delete cannot be refused here.
		// A delete on site wins over an update that is still being applied.
		final var isOther = this.update != null && this.update.thread != Thread.currentThread();
		if (isOther) {
			this.update.deletedOnSite.put(pid, this.current.get(pid).id());
			try {
				this.versionFiles.removeFromJournal(pid);
			} catch (IOException e) {
				this.fail("The journal cannot be written", e);
			}
		} else {
			this.remember(pid);
		}
		this.files.delete(pid);
		this.current.remove(pid);
		this.lastChange.remove(pid);
		this.changedAt = System.nanoTime();
		if (this.update == null) {
			this.recordChanges(Origin.ofThisThread().origin(), null);
		}
	}

	private void check(String id) throws IOException {
		if (this.update != null && this.update.thread != Thread.currentThread()) {
			this.log.warn("Refused a change of {}, because an update is being applied", id);
			throw new IOException("EnerOS is applying a configuration update. Try again.");
		}
		if (this.update == null && Origin.REMOTE.get()) {
			this.log.warn("Refused a remote change of {} that names no version", id);
			throw new IOException("A remote change must name the version it is based on");
		}
	}

	/** Keeps a file as it was before the update changed it for the first time. */
	@SuppressWarnings("unchecked")
	private void remember(String pid) throws IOException {
		if (this.update == null || this.update.before.containsKey(pid)) {
			return;
		}
		final var before = this.files.exists(pid) ? (Dictionary<String, Object>) this.files.load(pid) : null;
		this.versionFiles.addToJournal(pid, before);
		this.update.before.put(pid, before);
	}

	private static String lastChange(Dictionary<?, ?> properties) {
		return properties.get("_lastChangeBy") + "|" + properties.get("_lastChangeAt");
	}

	@Override
	public boolean exists(String pid) {
		return this.files.exists(pid);
	}

	@Override
	@SuppressWarnings("rawtypes")
	public Dictionary load(String pid) throws IOException {
		return this.files.load(pid);
	}

	@Override
	@SuppressWarnings("rawtypes")
	public Enumeration getDictionaries() throws IOException {
		return this.files.getDictionaries();
	}
}
