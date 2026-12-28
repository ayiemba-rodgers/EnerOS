package io.eneros.edge.configstore;

import static io.eneros.edge.configstore.Files.file;
import static java.nio.file.Files.exists;
import static java.nio.file.Files.readString;
import static java.nio.file.Files.walk;
import static java.nio.file.Files.writeString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;

class VersionStoreTest {

	private static final String SECRET = "s3cretValue";

	@TempDir
	private Path temporary;
	private Path folder;
	private final Files files = new Files();
	private VersionStore store;

	@BeforeEach
	void start() {
		this.folder = this.temporary.resolve("configuration");
		this.files.store("Ess.a", file("Ess.a", "id", "ess0", "power", 5));
		this.files.store("Meter.b", file("Meter.b", "id", "meter0", "password", SECRET));
		this.restart();
	}

	@AfterEach
	void clear() {
		Origin.REMOTE.remove();
	}

	private void restart() {
		this.store = new VersionStore(this.files, this.folder);
	}

	private JsonObject last() {
		final var all = new JsonObject();
		this.store.addVersionsSince(all, null);
		return all.getAsJsonArray("versions").asList().getLast().getAsJsonObject();
	}

	private int number() {
		return this.last().get("number").getAsInt();
	}

	private VersionStore.Update begin(String id) throws Exception {
		final var begin = this.store.begin(id, "user", this.store.active(), Origin.REMOTE_UPDATE);
		assertNull(begin.result());
		return begin.update();
	}

	private JsonObject result(String id, String basedOn) throws Exception {
		return this.store.begin(id, "user", basedOn, Origin.REMOTE_UPDATE).result();
	}

	private static void onSite(ThrowingRunnable change) {
		CompletableFuture.runAsync(() -> {
			try {
				change.run();
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}).join();
	}

	private interface ThrowingRunnable {
		void run() throws Exception;
	}

	private static String state(JsonObject result) {
		return result.get("state").getAsString();
	}

	// ---- versions ----

	@Test
	void theFirstStartMakesAVersion() {
		assertEquals(1, this.number());
		assertEquals("FOUND_AT_START", this.last().get("origin").getAsString());
		assertEquals(2, this.last().getAsJsonArray("changes").size());
		assertNull(this.store.fault());
	}

	@Test
	void aRestartWithoutAChangeMakesNoVersion() {
		final var active = this.store.active();
		this.restart();
		assertEquals(active, this.store.active());
	}

	@Test
	void eachChangeMakesOneVersion() throws Exception {
		final var before = this.store.active();
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 6));
		assertEquals(2, this.number());
		assertEquals(before, this.last().get("basedOn").getAsString());
		assertEquals("[{\"component\":\"ess0\",\"change\":\"updated\",\"settings\":[\"power\"]}]",
				this.last().get("changes").toString());
		this.store.delete("Ess.a");
		assertEquals("[{\"component\":\"ess0\",\"change\":\"deleted\"}]", this.last().get("changes").toString());
	}

	@Test
	void valuesThatAreNoSettingsMakeNoVersion() throws Exception {
		this.store.store("Ess.a",
				file("Ess.a", "id", "ess0", "power", 5, "_lastChangeAt", "now", "meter.id", "m", "meter.target", "x"));
		assertEquals(2, this.number()); // meter.id
		this.store.store("Ess.a",
				file("Ess.a", "id", "ess0", "power", 5, "_lastChangeAt", "later", "meter.id", "m", "meter.target", "y"));
		this.store.store("Core.Sum", file("Core.Sum", "id", "_sum"));
		assertEquals(3, this.number());
		this.store.store("Core.Sum", file("Core.Sum", "id", "_sum", "gridMaxActivePower", 10));
		assertEquals(3, this.number());
	}

	@Test
	void aChangeWhileEdgeIsStoppedIsFoundAtTheStart() {
		this.files.store("Ess.a", file("Ess.a", "id", "ess0", "power", 7));
		this.restart();
		assertEquals(2, this.number());
		assertEquals("FOUND_AT_START", this.last().get("origin").getAsString());
		assertEquals("not recorded", this.last().get("by").getAsString());
	}

	@Test
	void twoFilesWithTheSameIdAreBothFollowed() throws Exception {
		this.store.store("Ess.z", file("Ess.z", "id", "ess0", "power", 1));
		this.store.store("Ess.z", file("Ess.z", "id", "ess0", "power", 2));
		assertEquals(3, this.number());
	}

	@Test
	void theVersionFilesHoldNoValue() throws Exception {
		this.store.store("Meter.b", file("Meter.b", "id", "meter0", "password", SECRET + "2"));
		assertEquals(2, this.number());
		try (var all = walk(this.folder)) {
			for (var file : all.filter(java.nio.file.Files::isRegularFile).toList()) {
				assertFalse(readString(file).contains(SECRET), file.toString());
			}
		}
	}

	@Test
	void onlyTheLastVersionsAreKept() throws Exception {
		for (var i = 0; i < 1200; i++) {
			this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 100 + i));
		}
		this.restart();
		assertEquals(1201, this.number());
		final var all = new JsonObject();
		this.store.addVersionsSince(all, null);
		assertTrue(all.getAsJsonArray("versions").size() <= 1100);
	}

	// ---- updates ----

	@Test
	void anUpdateIsOneVersion() throws Exception {
		this.begin("u1");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		this.store.store("Ess.n", file("Ess.n", "id", "ess1"));
		assertEquals(1, this.number());
		final var result = this.store.commit();
		assertEquals("ACTIVE", state(result));
		assertEquals(this.store.active(), result.get("version").getAsString());
		assertEquals(2, this.number());
		assertEquals("REMOTE_UPDATE", this.last().get("origin").getAsString());
		assertEquals("user", this.last().get("by").getAsString());
		assertEquals(2, this.last().getAsJsonArray("changes").size());
	}

	@Test
	void anUpdateOnAnOldVersionIsSuperseded() throws Exception {
		final var old = this.store.active();
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 6));
		assertEquals("SUPERSEDED", state(this.result("u1", old)));
		// also if the numbers are the same, but the history is another one
		assertEquals("SUPERSEDED", state(this.result("u2", "2-00000000")));
	}

	@Test
	void theFirstResultOfAnUpdateIsKept() throws Exception {
		final var first = this.store.active();
		this.begin("applied");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		this.store.commit();
		this.begin("failed");
		this.store.cancel("reason");
		this.result("old", first);
		for (var i = 0; i < 2; i++) {
			assertEquals("ACTIVE", state(this.result("applied", first)));
			assertEquals("REJECTED", state(this.result("failed", this.store.active())));
			assertEquals("SUPERSEDED", state(this.result("old", this.store.active())));
			this.restart();
		}
		assertEquals(2, this.number());
	}

	@Test
	void aRemoteChangeWithoutAVersionIsRefused() {
		Origin.REMOTE.set(true);
		assertThrows(IOException.class,
				() -> this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 9)));
		assertEquals(5, this.files.all.get("Ess.a").get("power"));
	}

	@Test
	void aChangeOnSiteIsRefusedDuringAnUpdate() throws Exception {
		this.begin("u1");
		onSite(() -> assertThrows(IOException.class,
				() -> this.store.store("Meter.b", file("Meter.b", "id", "meter0", "x", 1))));
		this.store.commit();
		assertEquals(1, this.number());
	}

	@Test
	void aDeleteOnSiteDuringAnUpdateIsKept() throws Exception {
		this.begin("u1");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		onSite(() -> this.store.delete("Meter.b"));
		assertNull(this.store.commit());
		final var undo = this.store.toUndo();
		assertEquals(1, undo.size());
		this.store.store("Ess.a", undo.getFirst().getValue());
		assertEquals("SUPERSEDED", state(this.store.cancel(null)));
		assertEquals(5, this.files.all.get("Ess.a").get("power"));
		assertFalse(this.files.exists("Meter.b"));
		assertEquals(2, this.number());
		assertEquals("ON_SITE", this.last().get("origin").getAsString());
		assertEquals("[{\"component\":\"meter0\",\"change\":\"deleted\"}]", this.last().get("changes").toString());
	}

	@Test
	void aFailedUpdateLeavesNothingBehind() throws Exception {
		final var before = this.store.active();
		this.begin("u1");
		this.store.delete("Ess.a");
		this.store.store("Ess.n", file("Ess.n", "_felix_.cm.newConfiguration", true)); // the create then fails
		for (var undo : this.store.toUndo()) {
			if (undo.getValue() != null) { // Felix restores a deleted file under a new PID
				this.store.store("Ess.new", file("Ess.new", "id", "ess0", "power", 5));
			}
		}
		assertEquals("REJECTED", state(this.store.cancel("reason")));
		assertEquals(before, this.store.active());
		assertTrue(this.files.exists("Ess.new"));
		assertFalse(this.files.exists("Ess.n"));
	}

	@Test
	void twoUpdatesFromTheSameVersion() throws Exception {
		final var both = this.store.active();
		this.begin("u1");
		final var second = CompletableFuture.supplyAsync(() -> {
			try {
				return this.result("u2", both);
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		this.store.commit();
		assertEquals("SUPERSEDED", state(second.get(5, TimeUnit.SECONDS)));
	}

	// ---- Edge stops ----

	@Test
	void anUpdateThatWasCutOffIsUndone() throws Exception {
		final var before = this.store.active();
		this.begin("u1");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		this.store.store("Ess.n", file("Ess.n", "id", "ess1"));
		this.store.delete("Meter.b");
		this.restart();
		assertEquals(before, this.store.active());
		assertEquals(5, this.files.all.get("Ess.a").get("power"));
		assertEquals(SECRET, this.files.all.get("Meter.b").get("password"));
		assertFalse(this.files.exists("Ess.n"));
		assertEquals("REJECTED", state(this.result("u1", before)));
	}

	@Test
	void aDeleteOnSiteIsKeptWhenEdgeStops() throws Exception {
		this.begin("u1");
		this.store.store("Meter.b", file("Meter.b", "id", "meter0", "x", 1));
		onSite(() -> this.store.delete("Meter.b"));
		this.restart();
		assertFalse(this.files.exists("Meter.b"));
		assertEquals(2, this.number());
	}

	@Test
	void aStopAfterTheStateWasWrittenKeepsTheUpdate() throws Exception {
		this.begin("u1");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		final var history = readString(this.folder.resolve("versions.jsonl"));
		final var journal = readString(this.folder.resolve("journal/list"));
		this.store.commit();
		final var active = this.store.active();
		// as if Edge had stopped right after it wrote the state
		writeString(this.folder.resolve("versions.jsonl"), history);
		writeString(this.folder.resolve("journal/list"), journal);
		java.nio.file.Files.delete(this.folder.resolve("results.jsonl"));
		this.restart();
		assertEquals(active, this.store.active());
		assertEquals(8, this.files.all.get("Ess.a").get("power"));
		assertEquals("ACTIVE", state(this.result("u1", active)));
	}

	@Test
	void anOldJournalNeverUndoesNewerChanges() throws Exception {
		this.begin("u1");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 8));
		final var saved = this.temporary.resolve("journal");
		copy(this.folder.resolve("journal"), saved);
		this.store.commit();
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 9));
		copy(saved, this.folder.resolve("journal"));
		this.restart();
		assertEquals(9, this.files.all.get("Ess.a").get("power"));
		assertFalse(exists(this.folder.resolve("journal/list")));
	}

	private static void copy(Path from, Path to) throws IOException {
		java.nio.file.Files.createDirectories(to);
		try (var all = java.nio.file.Files.list(from)) {
			for (var file : all.toList()) {
				java.nio.file.Files.copy(file, to.resolve(file.getFileName()));
			}
		}
	}

	@Test
	void aLineThatWasCutOffIsIgnored() throws Exception {
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 6));
		final var active = this.store.active();
		writeString(this.folder.resolve("versions.jsonl"), "\n{\"id\":\"3-", StandardOpenOption.APPEND);
		this.restart();
		assertEquals(active, this.store.active());
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 7));
		this.restart();
		assertEquals(3, this.number());
		assertNull(this.store.fault());
	}

	// ---- damaged files ----

	@Test
	void aDamagedStateMakesANewVersion() throws Exception {
		final var before = this.store.active();
		writeString(this.folder.resolve("state.json"), "{\"version\":");
		this.restart();
		assertEquals(2, this.number());
		assertFalse(this.last().get("changesKnown").getAsBoolean());
		assertNull(this.store.fault());
		assertTrue(exists(this.folder.resolve("state.damaged.json")));
		assertEquals("SUPERSEDED", state(this.result("u1", before)));
	}

	@Test
	void aNewHistoryHasOtherIdentifiers() throws Exception {
		final var before = this.store.active();
		java.nio.file.Files.move(this.folder, this.temporary.resolve("old"));
		this.restart();
		assertEquals(1, this.number());
		assertNotEquals(before, this.store.active());
	}

	@Test
	void withoutVersionFilesOnlyRemoteUpdatesStop() throws Exception {
		// a file in place of the folder: nothing can be read or written there
		java.nio.file.Files.move(this.folder, this.temporary.resolve("old"));
		writeString(this.folder, "");
		this.restart();
		assertNotNull(this.store.fault());
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 6));
		assertEquals(6, this.files.all.get("Ess.a").get("power"));
		assertEquals("REJECTED", state(this.result("u1", "1-00000000")));

		// once it works again, the change gets its version, and the update can be sent again
		java.nio.file.Files.delete(this.folder);
		this.store.retry();
		assertNull(this.store.fault());
		assertEquals("SUPERSEDED", state(this.result("u1", "1-00000000")));
	}

	@Test
	void aChangeThatCouldNotBeRecordedGetsItsVersionLater() throws Exception {
		java.nio.file.Files.move(this.folder, this.temporary.resolve("old"));
		writeString(this.folder, "");
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 6));
		assertEquals(1, this.number());
		assertNotNull(this.store.fault());
		java.nio.file.Files.delete(this.folder);
		this.store.retry();
		assertEquals(2, this.number());
		assertEquals("[{\"component\":\"ess0\",\"change\":\"updated\",\"settings\":[\"power\"]}]",
				this.last().get("changes").toString());
	}

	@Test
	void changesDuringAFaultKeepTheirOrigin() throws Exception {
		java.nio.file.Files.move(this.folder, this.temporary.resolve("old"));
		writeString(this.folder, "");
		// a user in the local UI, then the software, then a delete by the software
		io.openems.edge.common.jsonapi.TestRequest.run(() -> this.store.store("Ess.a",
				file("Ess.a", "id", "ess0", "power", 6, "_lastChangeBy", "anna: Anna")));
		this.store.store("Ess.a", file("Ess.a", "id", "ess0", "power", 7, "_lastChangeBy", "anna: Anna"));
		this.store.delete("Meter.b");
		assertEquals(1, this.number());
		java.nio.file.Files.delete(this.folder);
		this.store.retry();

		final var all = new JsonObject();
		this.store.addVersionsSince(all, null);
		final var versions = all.getAsJsonArray("versions").asList().stream().map(v -> v.getAsJsonObject())
				.map(v -> v.get("number") + " " + v.get("origin").getAsString() + " " + v.get("by").getAsString() + " "
						+ v.getAsJsonArray("changes").get(0).getAsJsonObject().get("change").getAsString())
				.toList();
		assertEquals(java.util.List.of("1 FOUND_AT_START not recorded created", "2 ON_SITE anna: Anna updated",
				"3 AUTOMATIC not recorded updated", "4 AUTOMATIC not recorded deleted"), versions);
		assertNull(this.store.fault());

		final var active = this.store.active();
		this.restart();
		assertEquals(active, this.store.active());
		assertEquals(4, this.number());
	}

	// ---- restore ----

	private static Pending held() {
		return new Pending("1-a", java.util.List.of(new Pending.Item("Meter.b", "meter0", true, false,
				java.util.Set.of("password"), null)));
	}

	@Test
	void whatIsLeftToDoBelongsToTheVersion() throws Exception {
		this.begin("u1");
		this.store.setPending(held());
		this.store.store("Meter.b", file("Meter.b", "id", "meter0", "enabled", false));
		assertEquals("ACTIVE", state(this.store.commit()));
		this.restart();
		assertEquals(2, this.number());
		assertEquals("[{\"component\":\"meter0\",\"setting\":\"password\"}]",
				this.store.unfinishedRestore().get("missingSecrets").toString());

		// It stays inactive until the secret is there, whoever tries
		assertThrows(IOException.class,
				() -> this.store.store("Meter.b", file("Meter.b", "id", "meter0", "enabled", true)));
		this.store.store("Meter.b", file("Meter.b", "id", "meter0", "enabled", true, "password", "p"));
		assertNull(this.store.unfinishedRestore());
	}

	@Test
	void aRestoreThatFailsLeavesNothingToDo() throws Exception {
		this.begin("u1");
		this.store.setPending(held());
		this.store.store("Meter.b", file("Meter.b", "id", "meter0", "enabled", false));
		for (var file : this.store.toUndo()) {
			this.store.store(file.getKey(), file.getValue());
		}
		assertEquals("REJECTED", state(this.store.cancel("test")));
		assertNull(this.store.unfinishedRestore());
		assertEquals(1, this.number());
	}

	@Test
	void aRestoreThatChangesNothingStillGetsAVersion() throws Exception {
		this.begin("u1");
		this.store.setPending(Pending.NONE);
		assertEquals("ACTIVE", state(this.store.commit()));
		assertEquals(2, this.number());
	}
}
