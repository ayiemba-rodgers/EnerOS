package io.eneros.backend.directory;

import static io.eneros.backend.directory.api.EnerosRole.COMMISSIONING_ENGINEER;
import static io.eneros.backend.directory.api.EnerosRole.OPERATOR;
import static io.eneros.backend.directory.api.EnerosRole.PLATFORM_ADMINISTRATOR;
import static io.eneros.backend.directory.api.EnerosRole.VIEWER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.eneros.backend.directory.api.EnerosRole;
import io.eneros.backend.directory.api.Site;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.session.Role;

class DirectoryStoreTest {

	private static final String ADMIN = "admin-1";
	private static final String USER = "7d1c9a52-user";
	private static final Site SITE_1 = new Site("site-1", "edge1", "Nairobi 1");
	private static final Site SITE_2 = new Site("site-2", "edge2", "Nairobi 2");

	@TempDir
	Path tmp;

	private Path folder;
	private DirectoryStore store;

	@BeforeEach
	void setUp() throws Exception {
		this.folder = this.tmp.resolve("directory");
		this.store = new DirectoryStore(this.folder);
		this.store.addSite(ADMIN, SITE_1, ADMIN);
		this.store.addSite(ADMIN, SITE_2, ADMIN);
	}

	private DirectoryStore reload() throws IOException {
		return new DirectoryStore(this.folder);
	}

	private String file() throws IOException {
		return Files.readString(this.folder.resolve(DirectoryStore.FILE));
	}

	private List<JsonObject> record() throws IOException {
		return Files.readAllLines(this.folder.resolve(DirectoryStore.RECORD)).stream() //
				.map(l -> JsonParser.parseString(l).getAsJsonObject()).toList();
	}

	@Test
	void newDirectoryGivesNobodyAccess() throws Exception {
		final var empty = new DirectoryStore(this.tmp.resolve("empty"));
		assertTrue(empty.getSites().isEmpty());
		assertTrue(empty.getRoles(USER, "edge1").isEmpty());
		assertTrue(empty.getEdgeIdForKey("").isEmpty());
		assertTrue(empty.getEdgeIdForKey(null).isEmpty());
	}

	@Test
	void rolesApplyPerSiteAndSurviveRestart() throws Exception {
		this.store.addRole(ADMIN, USER, "edge1", OPERATOR);
		this.store.addRole(ADMIN, USER, "edge1", PLATFORM_ADMINISTRATOR);
		for (var s : List.of(this.store, this.reload())) {
			assertEquals(Set.of(OPERATOR, PLATFORM_ADMINISTRATOR), s.getRoles(USER, "edge1"));
			assertTrue(s.getRoles(USER, "edge2").isEmpty());
			assertTrue(s.getRoles("someone else", "edge1").isEmpty());
			assertTrue(s.getRoles(USER, "unknown").isEmpty());
			assertTrue(s.getRoles(null, "edge1").isEmpty());
			assertTrue(s.getRoles(USER, null).isEmpty());
			assertEquals(List.of(SITE_1, SITE_2), s.getSites());
		}
		this.store.removeRole(ADMIN, USER, "edge1", OPERATOR);
		this.store.removeRole(ADMIN, USER, "edge1", PLATFORM_ADMINISTRATOR);
		assertTrue(this.store.getRoles(USER, "edge1").isEmpty());
		assertTrue(this.reload().getRoles(USER, "edge1").isEmpty());
	}

	@Test
	void enerosRolesMapToOpenemsRoles() {
		assertNull(EnerosRole.toOpenemsRole(Set.of()));
		assertEquals(Role.GUEST, EnerosRole.toOpenemsRole(Set.of(VIEWER)));
		assertEquals(Role.OWNER, EnerosRole.toOpenemsRole(Set.of(OPERATOR)));
		assertEquals(Role.ADMIN, EnerosRole.toOpenemsRole(Set.of(COMMISSIONING_ENGINEER)));
		assertEquals(Role.GUEST, EnerosRole.toOpenemsRole(Set.of(PLATFORM_ADMINISTRATOR)));
		assertEquals(Role.ADMIN, EnerosRole.toOpenemsRole(Set.of(PLATFORM_ADMINISTRATOR, COMMISSIONING_ENGINEER)));
	}

	@Test
	void onlyTheLatestKeyIsValid() throws Exception {
		final var first = this.store.issueKey(ADMIN, "edge1");
		final var other = this.store.issueKey(ADMIN, "edge2");
		assertEquals(Optional.of("edge1"), this.store.getEdgeIdForKey(first));

		final var second = this.store.issueKey(ADMIN, "edge1");
		assertNotEquals(first, second);
		for (var s : List.of(this.store, this.reload())) {
			assertTrue(s.getEdgeIdForKey(first).isEmpty());
			assertEquals(Optional.of("edge1"), s.getEdgeIdForKey(second));
			assertEquals(Optional.of("edge2"), s.getEdgeIdForKey(other));
		}
		this.store.revokeKey(ADMIN, "edge1");
		for (var s : List.of(this.store, this.reload())) {
			assertTrue(s.getEdgeIdForKey(second).isEmpty());
			assertEquals(Optional.of("edge2"), s.getEdgeIdForKey(other));
			assertEquals(2, s.getSites().size());
		}
		assertThrows(OpenemsException.class, () -> this.store.revokeKey(ADMIN, "edge1"));
	}

	@Test
	void keysAreNeverWritten() throws Exception {
		final var key = this.store.issueKey(ADMIN, "edge1");
		assertTrue(key.length() >= 43);
		assertFalse(this.file().contains(key));
		assertFalse(Files.readString(this.folder.resolve(DirectoryStore.RECORD)).contains(key));
		// The stored value is not a valid key
		final var hash = JsonParser.parseString(this.file()).getAsJsonObject().getAsJsonArray("sites").get(0)
				.getAsJsonObject().get("keySha256").getAsString();
		assertTrue(this.store.getEdgeIdForKey(hash).isEmpty());
		assertFalse(Files.readString(this.folder.resolve(DirectoryStore.RECORD)).contains(hash));
	}

	@Test
	void everyChangeIsRecorded() throws Exception {
		this.store.issueKey(ADMIN, "edge1");
		this.store.issueKey(ADMIN, "edge1");
		this.store.revokeKey(ADMIN, "edge1");
		this.store.addRole(ADMIN, USER, "edge2", VIEWER);
		this.store.removeRole("admin-2", USER, "edge2", VIEWER);
		final var record = this.record();
		assertEquals(List.of("SITE_ADDED", "SITE_ADDED", "KEY_ISSUED", "KEY_REPLACED", "KEY_REVOKED", "ROLE_ADDED",
				"ROLE_REMOVED"), record.stream().map(r -> r.get("action").getAsString()).toList());
		assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L),
				record.stream().map(r -> r.get("revision").getAsLong()).toList());
		final var last = record.getLast();
		assertEquals("admin-2", last.get("actor").getAsString());
		assertEquals(USER, last.get("user").getAsString());
		assertEquals("VIEWER", last.get("role").getAsString());
		assertEquals("site-2", last.get("site").getAsString());
		assertTrue(last.get("time").getAsString().endsWith("Z"));
	}

	@Test
	void givesTheChangesAfterARevision() throws Exception {
		this.store.addRole(ADMIN, USER, "edge2", VIEWER);
		assertEquals(3, this.store.getChanges(0).size());
		final var last = this.store.getChanges(2);
		assertEquals(1, last.size());
		assertEquals("ROLE_ADDED", last.getFirst().action());
		assertEquals("edge2", last.getFirst().edgeId());
		assertEquals(USER, last.getFirst().userId());
		assertEquals("VIEWER", last.getFirst().role());
		assertTrue(this.store.getChanges(3).isEmpty());
		Files.writeString(this.folder.resolve(DirectoryStore.RECORD), "{\"rev",
				java.nio.file.StandardOpenOption.APPEND);
		assertEquals(3, this.store.getChanges(0).size());
	}

	@Test
	void recordIsCompletedAfterPowerCut() throws Exception {
		this.store.addRole(ADMIN, USER, "edge1", VIEWER);
		final var file = this.folder.resolve(DirectoryStore.RECORD);
		final var lines = Files.readAllLines(file);
		// The directory was written, the record only in part
		Files.writeString(file, lines.get(0) + "\n" + lines.get(1) + "\n" + lines.get(2).substring(0, 20));
		this.reload();
		assertEquals(lines.get(2), Files.readAllLines(file).getLast());
		final var size = Files.size(file);
		this.reload();
		assertEquals(size, Files.size(file));
	}

	@Test
	void noChangeWithoutRecord() throws Exception {
		final var file = this.folder.resolve(DirectoryStore.RECORD);
		Files.delete(file);
		Files.createDirectory(file); // cannot be written
		this.store.addRole(ADMIN, USER, "edge1", VIEWER); // recorded in the directory file only
		assertThrows(OpenemsException.class, () -> this.store.addRole(ADMIN, USER, "edge1", OPERATOR));
		assertEquals(Set.of(VIEWER), this.store.getRoles(USER, "edge1"));
		Files.delete(file);
		this.store.addRole(ADMIN, USER, "edge1", OPERATOR);
		assertEquals(List.of("VIEWER", "OPERATOR"),
				this.record().stream().map(r -> r.get("role").getAsString()).toList());
	}

	@Test
	void changeThatCannotBeStoredDoesNotApply() throws Exception {
		final var key = this.store.issueKey(ADMIN, "edge1");
		Files.createDirectory(this.folder.resolve(DirectoryStore.FILE + ".tmp"));
		assertThrows(OpenemsException.class, () -> this.store.addRole(ADMIN, USER, "edge1", OPERATOR));
		assertThrows(OpenemsException.class, () -> this.store.revokeKey(ADMIN, "edge1"));
		assertTrue(this.store.getRoles(USER, "edge1").isEmpty());
		assertEquals(Optional.of("edge1"), this.store.getEdgeIdForKey(key));
		assertEquals(3, this.record().size());
	}

	@Test
	void restoredDirectoryNeverReusesARevision() throws Exception {
		final var old = this.file();
		this.store.issueKey(ADMIN, "edge1");
		this.store.revokeKey(ADMIN, "edge1");
		Files.writeString(this.folder.resolve(DirectoryStore.FILE), old);
		this.reload().addRole(ADMIN, USER, "edge1", VIEWER);
		assertEquals(5, this.record().getLast().get("revision").getAsLong());
	}

	@Test
	void damagedDirectoryIsRefused() throws Exception {
		this.store.addRole(ADMIN, USER, "edge1", VIEWER);
		final var good = this.file();
		for (var bad : List.of("", "{", "[]", good.substring(0, good.length() / 2), //
				good.replace("\"VIEWER\"\n", "\"ROOT\"\n"), //
				good.replace("edge2", "edge1"), //
				good.replace("site-2", "site-1"), //
				good.replace("\"format\": 1", "\"format\": 2"))) {
			assertNotEquals(good, bad);
			Files.writeString(this.folder.resolve(DirectoryStore.FILE), bad);
			assertThrows(IOException.class, this::reload, bad);
		}
	}

	@Test
	void invalidChangesAreRefused() throws Exception {
		final var before = this.file();
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site("site-1", "edge3", "x"), ADMIN));
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site("site-3", "edge1", "x"), ADMIN));
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site("site-3", "../e", "x"), ADMIN));
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site("site-3", "edge3", "a\nb"), ADMIN));
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site(null, "edge3", "x"), ADMIN));
		assertThrows(OpenemsException.class, () -> this.store.issueKey(ADMIN, "edge3"));
		assertThrows(OpenemsException.class, () -> this.store.issueKey(" ", "edge1"));
		assertThrows(OpenemsException.class, () -> this.store.addRole(null, USER, "edge1", VIEWER));
		assertThrows(OpenemsException.class, () -> this.store.addRole(ADMIN, "", "edge1", VIEWER));
		assertThrows(OpenemsException.class, () -> this.store.removeRole(ADMIN, USER, "edge1", VIEWER));
		assertEquals(before, this.file());
	}

	@Test
	void aNewSiteHasAPlatformAdministrator() throws Exception {
		assertThrows(OpenemsException.class, () -> this.store.addSite(ADMIN, new Site("site-3", "edge3", "x"), " "));
		assertTrue(this.store.getSite("edge3").isEmpty());
		for (var s : List.of(this.store, this.reload())) {
			assertEquals(Set.of(PLATFORM_ADMINISTRATOR), s.getRoles(ADMIN, "edge1"));
			assertTrue(s.isPlatformAdministrator(ADMIN));
			assertFalse(s.isPlatformAdministrator(USER));
			assertFalse(s.isPlatformAdministrator(null));
		}
		final var first = this.record().getFirst();
		assertEquals(ADMIN, first.get("user").getAsString());
		assertEquals("PLATFORM_ADMINISTRATOR", first.get("role").getAsString());
	}

	@Test
	void theLastPlatformAdministratorStays() throws Exception {
		this.store.addRole(ADMIN, ADMIN, "edge1", VIEWER);
		assertThrows(OpenemsException.class,
				() -> this.store.removeRole(ADMIN, ADMIN, "edge1", PLATFORM_ADMINISTRATOR));
		this.store.removeRole(ADMIN, ADMIN, "edge1", VIEWER);
		this.store.addRole(ADMIN, USER, "edge1", PLATFORM_ADMINISTRATOR);
		this.store.removeRole(ADMIN, ADMIN, "edge1", PLATFORM_ADMINISTRATOR);
		assertThrows(OpenemsException.class,
				() -> this.store.removeRole(USER, USER, "edge1", PLATFORM_ADMINISTRATOR));
		assertEquals(Set.of(PLATFORM_ADMINISTRATOR), this.store.getRoles(ADMIN, "edge2"));
	}

	@Test
	void accessShowsRolesButNoKey() throws Exception {
		assertTrue(this.store.getAccess("edge9").isEmpty());
		assertTrue(this.store.getAccess(null).isEmpty());
		assertFalse(this.store.getAccess("edge1").get().hasKey());
		this.store.issueKey(ADMIN, "edge1");
		this.store.addRole(ADMIN, USER, "edge1", OPERATOR);
		final var access = this.store.getAccess("edge1").get();
		assertTrue(access.hasKey());
		assertEquals(SITE_1, access.site());
		assertEquals(java.util.Map.of(ADMIN, Set.of(PLATFORM_ADMINISTRATOR), USER, Set.of(OPERATOR)), access.roles());
	}

	private Path firstAdministrator(String folder, String user, String edge) throws IOException {
		final var file = Files.createDirectories(this.tmp.resolve(folder)).resolve(FirstAdministrator.FILE);
		return Files.writeString(file, "user=" + user + "\nsite=s1\nedge=" + edge + "\nname=Site \u00e9 1\n");
	}

	@Test
	void theFirstPlatformAdministratorIsMadeOnce() throws Exception {
		final var file = this.firstAdministrator("first", USER, "edge1");
		final var folder = file.getParent();
		final var first = new DirectoryStore(folder);
		FirstAdministrator.apply(folder, first);
		assertFalse(Files.exists(file));
		assertEquals(Set.of(PLATFORM_ADMINISTRATOR), first.getRoles(USER, "edge1"));
		assertEquals(List.of(new Site("s1", "edge1", "Site \u00e9 1")), first.getSites());
		assertTrue(Files.readString(folder.resolve(DirectoryStore.RECORD)).contains("Backend host"));

		// Never again, and no file changes nothing
		this.firstAdministrator("first", "attacker", "edge2");
		FirstAdministrator.apply(folder, first);
		FirstAdministrator.apply(folder, first);
		assertFalse(Files.exists(file));
		assertFalse(first.isPlatformAdministrator("attacker"));
		assertEquals(1, first.getSites().size());
	}

	@Test
	void anUnusableFirstAdministratorFileGivesNoAccess() throws Exception {
		for (var bad : List.of("", "user=x", "user=\nsite=s\nedge=e\nname=n", "user=x\nsite=../s\nedge=e\nname=n",
				"user=x\\u00zz")) {
			final var file = this.firstAdministrator("bad", USER, "edge1");
			Files.writeString(file, bad);
			final var s = new DirectoryStore(file.getParent());
			FirstAdministrator.apply(file.getParent(), s);
			assertTrue(s.getSites().isEmpty(), bad);
			assertFalse(Files.exists(file));
		}
	}

	@Test
	void filesAreReadableByTheirOwnerOnly() throws Exception {
		assertEquals("rwx------", permissions(this.folder));
		assertEquals("rw-------", permissions(this.folder.resolve(DirectoryStore.FILE)));
		assertEquals("rw-------", permissions(this.folder.resolve(DirectoryStore.RECORD)));
	}

	private static String permissions(Path path) throws IOException {
		return java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(path));
	}
}
