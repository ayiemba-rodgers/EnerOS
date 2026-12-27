package io.eneros.backend.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class AuditFilesTest {

	private static final String DECEMBER = "audit-2026-12.jsonl";

	private static final class TestClock extends Clock {
		private Instant now = Instant.parse("2026-12-27T10:00:00Z");

		@Override
		public Instant instant() {
			return this.now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}

	@TempDir
	Path tmp;

	private final TestClock clock = new TestClock();
	private Path folder;
	private AuditFiles files;

	@BeforeEach
	void setUp() throws Exception {
		this.folder = this.tmp.resolve("audit");
		this.files = this.open();
	}

	private AuditFiles open() throws IOException {
		return new AuditFiles(this.folder, this.clock);
	}

	private void add(String... values) throws IOException {
		for (var value : values) {
			final var o = new JsonObject();
			o.addProperty("operation", value);
			this.files.append(o);
		}
	}

	private List<String> lines(String file) throws IOException {
		return new ArrayList<>(Files.readAllLines(this.folder.resolve(file)));
	}

	private void write(String file, List<String> lines) throws IOException {
		Files.write(this.folder.resolve(file), lines);
	}

	private String problem(String... reference) throws IOException {
		final var map = new java.util.HashMap<Long, String>();
		for (var r : reference) {
			map.put(Long.valueOf(r.split(":")[0]), r.split(":")[1]);
		}
		return Chain.verify(this.folder, map).problem();
	}

	@Test
	void recordsFormAChainAcrossRestartsAndMonths() throws Exception {
		this.add("a", "b\n\"c\u2028");
		this.files = this.open();
		this.add("d");
		this.clock.now = Instant.parse("2027-01-01T00:00:00Z");
		this.add("e");
		this.files = this.open();
		this.add("f");
		assertEquals(3, this.lines(DECEMBER).size());
		assertEquals(2, this.lines("audit-2027-01.jsonl").size());
		final var report = Chain.verify(this.folder, Map.of());
		assertNull(report.problem());
		assertEquals(5, report.records());
		assertEquals(this.files.reference(), report.last() + ":" + report.lastHash());
		assertEquals("b\n\"c\u2028", JsonParser.parseString(this.lines(DECEMBER).get(1)).getAsJsonObject()
				.get("operation").getAsString());
	}

	@Test
	void findsEveryKindOfChange() throws Exception {
		this.add("a", "b", "c", "d");
		final var reference = this.files.reference();
		final var good = this.lines(DECEMBER);
		assertNull(this.problem(reference));

		final var changed = new ArrayList<>(good);
		changed.set(1, changed.get(1).replace("\"b\"", "\"x\""));
		this.write(DECEMBER, changed);
		assertNotNull(this.problem());

		final var deleted = new ArrayList<>(good);
		deleted.remove(2);
		this.write(DECEMBER, deleted);
		assertNotNull(this.problem());

		final var added = new ArrayList<>(good);
		added.add(2, good.get(1));
		this.write(DECEMBER, added);
		assertNotNull(this.problem());

		final var firstDeleted = new ArrayList<>(good);
		firstDeleted.removeFirst();
		this.write(DECEMBER, firstDeleted);
		assertNull(this.problem()); // looks like an old file that was deleted
		assertNotNull(this.problem("1:" + Chain.hash(good.getFirst())));

		// Only the reference value shows a change at the end
		this.write(DECEMBER, good.subList(0, 3));
		assertNull(this.problem());
		assertNotNull(this.problem(reference));
		changed.set(1, good.get(1));
		changed.set(3, good.get(3).replace("\"d\"", "\"x\""));
		this.write(DECEMBER, changed);
		assertNull(this.problem());
		assertNotNull(this.problem(reference));
	}

	@Test
	void continuesAfterAPowerCut() throws Exception {
		this.add("a", "b");
		final var file = this.folder.resolve(DECEMBER);
		Files.writeString(file, "{\"seq\":3,\"prev\":\"00", StandardOpenOption.APPEND);
		this.files = this.open();
		this.add("c");
		assertNull(this.problem());
		assertEquals(3, this.lines(DECEMBER).size());

		// Stopped while the first record of a new month was written
		Files.writeString(this.folder.resolve("audit-2027-01.jsonl"), "{\"se");
		this.clock.now = Instant.parse("2027-01-01T00:00:00Z");
		this.files = this.open();
		this.add("d");
		final var report = Chain.verify(this.folder, Map.of());
		assertNull(report.problem());
		assertEquals(4, report.last());
	}

	@Test
	void aFailedWriteChangesNothing() throws Exception {
		this.add("a");
		this.clock.now = Instant.parse("2027-01-01T00:00:00Z");
		final var blocked = Files.createDirectory(this.folder.resolve("audit-2027-01.jsonl"));
		assertThrows(IOException.class, () -> this.add("b"));
		Files.delete(blocked);
		this.add("c");
		final var report = Chain.verify(this.folder, Map.of());
		assertNull(report.problem());
		assertEquals(2, report.records());
	}

	@Test
	void noticesAnotherProgram() throws Exception {
		this.add("a", "b", "c");
		this.write(DECEMBER, this.lines(DECEMBER).subList(0, 2));
		this.add("d");
		final var lines = this.lines(DECEMBER);
		assertEquals(4, lines.size());
		assertTrue(lines.get(2).contains("changed by another program"));
		Files.delete(this.folder.resolve(DECEMBER));
		this.add("e");
		assertTrue(this.lines(DECEMBER).getFirst().contains("changed by another program"));
		assertTrue(this.lines(DECEMBER).getFirst().startsWith("{\"seq\":5,"));
	}

	@Test
	void aClockThatGoesBackDoesNotBreakTheChain() throws Exception {
		this.add("a");
		this.clock.now = Instant.parse("2026-11-01T00:00:00Z");
		this.add("b");
		this.files = this.open();
		this.add("c");
		assertEquals(3, this.lines(DECEMBER).size());
		assertNull(this.problem());
	}

	@Test
	void deletesOnlyOldFiles() throws Exception {
		this.add("a");
		this.clock.now = Instant.parse("2027-01-15T00:00:00Z");
		this.add("b");
		this.clock.now = Instant.parse("2028-12-31T23:59:59Z");
		assertEquals(List.of(), this.files.deleteOlderThan(24));
		this.clock.now = Instant.parse("2029-01-01T00:00:00Z");
		assertEquals(List.of(DECEMBER), this.files.deleteOlderThan(24));
		// Never the newest file, because the chain continues from it
		this.clock.now = Instant.parse("2035-01-01T00:00:00Z");
		assertEquals(List.of(), this.files.deleteOlderThan(24));
		this.add("c");
		assertNull(this.problem());
		assertEquals(List.of("audit-2027-01.jsonl"), this.files.deleteOlderThan(24));
		assertNull(this.problem());
	}

	@Test
	void onlyTheOwnerCanReadTheFiles() throws Exception {
		this.add("a");
		AuditFiles.replace(this.folder.resolve("position.json"), "{}");
		assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(this.folder)));
		for (var name : List.of(DECEMBER, "position.json")) {
			assertEquals("rw-------",
					PosixFilePermissions.toString(Files.getPosixFilePermissions(this.folder.resolve(name))));
		}
	}

	@Test
	void theCommandReportsTheResult() throws Exception {
		assertEquals(1, Verify.run(this.folder.toString())); // no records
		this.add("a", "b");
		assertEquals(0, Verify.run(this.folder.toString(), this.files.reference()));
		assertEquals(1, Verify.run(this.folder.toString(), "9:" + Chain.START));
		assertEquals(2, Verify.run(this.folder.toString(), "nonsense"));
		assertEquals(2, Verify.run(this.tmp.resolve("missing").toString()));
		assertFalse(Files.exists(this.tmp.resolve("missing")));
	}
}
