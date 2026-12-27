package io.eneros.backend.directory;

import static io.eneros.backend.directory.api.EnerosRole.PLATFORM_ADMINISTRATOR;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.eneros.backend.directory.api.Directory.Access;
import io.eneros.backend.directory.api.Directory.Change;
import io.eneros.backend.directory.api.EnerosRole;
import io.eneros.backend.directory.api.Site;
import io.openems.common.exceptions.OpenemsException;

/**
 * Holds the directory in memory and in one file. The file is replaced in one
 * step at every change.
 *
 * <p>
 * Every change is also added to a change record. The directory file holds the
 * latest change too, so that the record can be completed after a power cut
 * between the two writes.
 */
final class DirectoryStore {

	static final String FILE = "directory.json";
	static final String RECORD = "changes.jsonl";

	private static final int FORMAT = 1;
	private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");
	private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
	/** No control characters: they could forge lines in a log. */
	private static final Pattern TEXT = Pattern.compile("[^\\p{Cntrl}\\p{Zl}\\p{Zp}]{1,200}");

	/** One site. The key hash is null if the Edge has no valid key. */
	private record Entry(Site site, String keyHash, Map<String, Set<EnerosRole>> roles) {
	}

	/** Never changed after it was created. */
	private record State(long revision, Map<String, Entry> entries, Map<String, String> edgeIdByHash,
			JsonObject change) {

		private static State of(long revision, Map<String, Entry> entries, JsonObject change) {
			return new State(revision, entries, entries.values().stream() //
					.filter(e -> e.keyHash != null) //
					.collect(Collectors.toUnmodifiableMap(Entry::keyHash, e -> e.site.edgeId())), change);
		}
	}

	private final Logger log = LoggerFactory.getLogger(DirectoryStore.class);
	private final SecureRandom random = new SecureRandom();
	private final Path file;
	private final Path record;

	private volatile State state;
	private boolean recordComplete = true;

	/**
	 * Reads the directory. A missing file is an empty directory, which gives nobody
	 * access.
	 *
	 * @param folder the folder of the directory
	 * @throws IOException if the directory cannot be read or is not valid
	 */
	DirectoryStore(Path folder) throws IOException {
		Files.createFolder(folder);
		this.file = folder.resolve(FILE);
		this.record = folder.resolve(RECORD);
		final var recorded = this.lastRecordedRevision();
		final State stored;
		if (java.nio.file.Files.exists(this.file)) {
			try {
				stored = parse(java.nio.file.Files.readString(this.file));
			} catch (RuntimeException e) {
				// The message of a parse error can hold content of the file
				throw new IOException(this.file + " is not a valid directory (" + e.getClass().getSimpleName() + ")");
			}
		} else {
			stored = State.of(0, Map.of(), null);
		}
		if (recorded > stored.revision) {
			this.log.error("The directory is older than its change record (revision {} < {}). "
					+ "Edge keys and roles that were revoked since then are valid again. Revoke them again.",
					stored.revision, recorded);
		}
		// Never use a revision twice
		this.state = new State(Math.max(recorded, stored.revision), stored.entries, stored.edgeIdByHash, stored.change);
		if (stored.revision > recorded && stored.change != null) {
			this.recordComplete = false;
			this.completeRecord();
		}
	}

	List<Site> getSites() {
		return this.state.entries.values().stream().map(Entry::site).toList();
	}

	Optional<Site> getSite(String edgeId) {
		return Optional.ofNullable(edgeId).map(this.state.entries::get).map(Entry::site);
	}

	Set<EnerosRole> getRoles(String userId, String edgeId) {
		if (userId == null || edgeId == null) {
			return Set.of();
		}
		final var entry = this.state.entries.get(edgeId);
		return entry == null ? Set.of() : entry.roles.getOrDefault(userId, Set.of());
	}

	Optional<Access> getAccess(String edgeId) {
		return Optional.ofNullable(edgeId).map(this.state.entries::get)
				.map(e -> new Access(e.site, e.keyHash != null, e.roles));
	}

	boolean isPlatformAdministrator(String userId) {
		return userId != null && this.state.entries.values().stream() //
				.anyMatch(e -> e.roles.getOrDefault(userId, Set.of()).contains(PLATFORM_ADMINISTRATOR));
	}

	Optional<String> getEdgeIdForKey(String key) {
		return Optional.ofNullable(key).map(k -> this.state.edgeIdByHash.get(hash(k)));
	}

	synchronized void addSite(String actor, Site site, String administrator) throws OpenemsException {
		check(ID, site.siteId(), "Site-ID");
		check(ID, site.edgeId(), "Edge-ID");
		check(TEXT, site.name(), "site name");
		check(TEXT, administrator, "User-ID");
		for (var other : this.getSites()) {
			if (other.siteId().equals(site.siteId()) || other.edgeId().equals(site.edgeId())) {
				throw new OpenemsException("The Site-ID or Edge-ID is already registered");
			}
		}
		this.store(actor, "SITE_ADDED", new Entry(site, null, Map.of(administrator, Set.of(PLATFORM_ADMINISTRATOR))),
				administrator, PLATFORM_ADMINISTRATOR);
	}

	/**
	 * Makes the first Platform Administrator, and registers the site if needed.
	 *
	 * @param actor         who makes the change
	 * @param site          the {@link Site}
	 * @param administrator the User-ID
	 * @throws OpenemsException if there is a Platform Administrator already, or the
	 *                          change is not valid or cannot be stored
	 */
	synchronized void addFirstAdministrator(String actor, Site site, String administrator) throws OpenemsException {
		if (this.state.entries.values().stream().anyMatch(e -> countAdministrators(e) > 0)) {
			throw new OpenemsException("There is a Platform Administrator already");
		}
		if (this.getSite(site.edgeId()).filter(site::equals).isPresent()) {
			this.addRole(actor, administrator, site.edgeId(), PLATFORM_ADMINISTRATOR);
		} else {
			this.addSite(actor, site, administrator);
		}
	}

	private static long countAdministrators(Entry entry) {
		return entry.roles.values().stream().filter(r -> r.contains(PLATFORM_ADMINISTRATOR)).count();
	}

	synchronized String issueKey(String actor, String edgeId) throws OpenemsException {
		final var entry = this.entry(edgeId);
		final var bytes = new byte[32];
		this.random.nextBytes(bytes);
		final var key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		this.store(actor, entry.keyHash == null ? "KEY_ISSUED" : "KEY_REPLACED",
				new Entry(entry.site, hash(key), entry.roles), null, null);
		return key;
	}

	synchronized void revokeKey(String actor, String edgeId) throws OpenemsException {
		final var entry = this.entry(edgeId);
		if (entry.keyHash == null) {
			throw new OpenemsException("Edge [" + edgeId + "] has no key");
		}
		this.store(actor, "KEY_REVOKED", new Entry(entry.site, null, entry.roles), null, null);
	}

	synchronized void addRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException {
		check(TEXT, userId, "User-ID");
		final var entry = this.entry(edgeId);
		final var roles = roles(entry, userId);
		if (!roles.add(role)) {
			throw new OpenemsException("The user already has this role on the site");
		}
		this.store(actor, "ROLE_ADDED", with(entry, userId, roles), userId, role);
	}

	synchronized void removeRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException {
		check(TEXT, userId, "User-ID");
		final var entry = this.entry(edgeId);
		final var roles = roles(entry, userId);
		if (!roles.remove(role)) {
			throw new OpenemsException("The user does not have this role on the site");
		}
		if (role == PLATFORM_ADMINISTRATOR && countAdministrators(entry) == 1) {
			throw new OpenemsException("This is the last Platform Administrator of the site. Add another one first");
		}
		this.store(actor, "ROLE_REMOVED", with(entry, userId, roles), userId, role);
	}

	private Entry entry(String edgeId) throws OpenemsException {
		final var entry = edgeId == null ? null : this.state.entries.get(edgeId);
		if (entry == null) {
			throw new OpenemsException("The Edge-ID is not registered");
		}
		return entry;
	}

	private static Set<EnerosRole> roles(Entry entry, String userId) {
		final var result = EnumSet.noneOf(EnerosRole.class);
		result.addAll(entry.roles.getOrDefault(userId, Set.of()));
		return result;
	}

	private static Entry with(Entry entry, String userId, Set<EnerosRole> roles) {
		final var all = new TreeMap<>(entry.roles);
		if (roles.isEmpty()) {
			all.remove(userId);
		} else {
			all.put(userId, Set.copyOf(roles));
		}
		return new Entry(entry.site, entry.keyHash, Map.copyOf(all));
	}

	/** Stores a change. It applies only after it is on disk. */
	private void store(String actor, String action, Entry entry, String userId, EnerosRole role)
			throws OpenemsException {
		check(TEXT, actor, "actor");
		if (!this.completeRecord()) {
			throw new OpenemsException("The change record cannot be written. No change was made");
		}
		final var change = new JsonObject();
		change.addProperty("revision", this.state.revision + 1);
		change.addProperty("time", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
		change.addProperty("actor", actor);
		change.addProperty("action", action);
		change.addProperty("site", entry.site.siteId());
		change.addProperty("edge", entry.site.edgeId());
		if (userId != null) {
			change.addProperty("user", userId);
			change.addProperty("role", role.name());
		}
		final var entries = new TreeMap<>(this.state.entries);
		entries.put(entry.site.edgeId(), entry);
		final var next = State.of(this.state.revision + 1, java.util.Collections.unmodifiableMap(entries), change);
		try {
			Files.replace(this.file, toJson(next));
		} catch (IOException e) {
			this.log.error("The directory cannot be written: {}", e.toString());
			throw new OpenemsException("The directory cannot be written. No change was made");
		}
		this.state = next;
		this.recordComplete = false;
		this.completeRecord();
	}

	/** Adds the latest change to the record, unless that is done already. */
	private synchronized boolean completeRecord() {
		if (!this.recordComplete) {
			try {
				Files.append(this.record, this.state.change.toString());
				this.recordComplete = true;
			} catch (IOException e) {
				this.log.error("The change record cannot be written: {}", e.toString());
			}
		}
		return this.recordComplete;
	}

	private long lastRecordedRevision() throws IOException {
		if (!java.nio.file.Files.exists(this.record)) {
			return 0;
		}
		final var content = java.nio.file.Files.readString(this.record);
		if (!content.isEmpty() && !content.endsWith("\n")) {
			// A power cut stopped the last write. End that line, so that the next one is readable
			Files.append(this.record, "");
		}
		var result = 0L;
		for (var line : content.split("\n")) {
			try {
				result = Math.max(result,
						JsonParser.parseString(line).getAsJsonObject().get("revision").getAsLong());
			} catch (RuntimeException e) {
				if (!line.isBlank()) {
					this.log.warn("The change record has a line that cannot be read");
				}
			}
		}
		return result;
	}

	/** Gets the recorded changes after a revision. A line that cannot be read is left out. */
	List<Change> getChanges(long afterRevision) throws OpenemsException {
		if (this.state.revision <= afterRevision || !java.nio.file.Files.exists(this.record)) {
			return List.of();
		}
		final var result = new java.util.ArrayList<Change>();
		try {
			for (var line : java.nio.file.Files.readAllLines(this.record)) {
				final var change = parseChange(line);
				if (change != null && change.revision() > afterRevision) {
					result.add(change);
				}
			}
		} catch (IOException e) {
			throw new OpenemsException("The change record cannot be read");
		}
		return result;
	}

	private static Change parseChange(String line) {
		try {
			final var o = JsonParser.parseString(line).getAsJsonObject();
			return new Change(o.get("revision").getAsLong(), Instant.parse(o.get("time").getAsString()),
					o.get("actor").getAsString(), o.get("action").getAsString(), o.get("edge").getAsString(),
					o.has("user") ? o.get("user").getAsString() : null,
					o.has("role") ? o.get("role").getAsString() : null);
		} catch (RuntimeException e) {
			return null; // a power cut stopped this line, and it was written again
		}
	}

	private static String toJson(State state) {
		final var sites = new JsonArray();
		for (var entry : state.entries.values()) {
			final var roles = new JsonObject();
			new TreeMap<>(entry.roles).forEach((user, set) -> {
				final var array = new JsonArray();
				new TreeSet<>(set).forEach(r -> array.add(r.name()));
				roles.add(user, array);
			});
			final var site = new JsonObject();
			site.addProperty("site", entry.site.siteId());
			site.addProperty("edge", entry.site.edgeId());
			site.addProperty("name", entry.site.name());
			if (entry.keyHash != null) {
				site.addProperty("keySha256", entry.keyHash);
			}
			site.add("roles", roles);
			sites.add(site);
		}
		final var result = new JsonObject();
		result.addProperty("format", FORMAT);
		result.addProperty("revision", state.revision);
		result.add("change", state.change);
		result.add("sites", sites);
		return new GsonBuilder().setPrettyPrinting().create().toJson(result);
	}

	/** Throws a RuntimeException if anything is missing, unknown, or used twice. */
	private static State parse(String content) {
		final var json = JsonParser.parseString(content).getAsJsonObject();
		require(json.get("format").getAsInt() == FORMAT);
		final var entries = new TreeMap<String, Entry>();
		final var siteIds = new TreeSet<String>();
		for (var element : json.getAsJsonArray("sites")) {
			final var o = element.getAsJsonObject();
			final var site = new Site(o.get("site").getAsString(), o.get("edge").getAsString(),
					o.get("name").getAsString());
			require(ID.matcher(site.siteId()).matches() && ID.matcher(site.edgeId()).matches());
			final var hash = o.has("keySha256") ? o.get("keySha256").getAsString() : null;
			require(hash == null || HASH.matcher(hash).matches());
			final var roles = new TreeMap<String, Set<EnerosRole>>();
			for (var user : o.getAsJsonObject("roles").entrySet()) {
				final var set = EnumSet.noneOf(EnerosRole.class);
				user.getValue().getAsJsonArray().forEach(r -> set.add(EnerosRole.valueOf(r.getAsString())));
				roles.put(user.getKey(), Set.copyOf(set));
			}
			require(siteIds.add(site.siteId()));
			require(entries.put(site.edgeId(), new Entry(site, hash, Map.copyOf(roles))) == null);
		}
		return State.of(json.get("revision").getAsLong(), java.util.Collections.unmodifiableMap(entries),
				json.getAsJsonObject("change"));
	}

	private static void require(boolean condition) {
		if (!condition) {
			throw new IllegalArgumentException();
		}
	}

	private static void check(Pattern pattern, String value, String name) throws OpenemsException {
		if (value == null || value.isBlank() || !pattern.matcher(value).matches()) {
			throw new OpenemsException("The " + name + " is missing or not valid");
		}
	}

	/** A plain hash is enough: the keys are random and 256 bits long. */
	private static String hash(String key) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
