package io.eneros.edge.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class EntriesTest {

	private static final long TIME = 1798532705876L; // 2026-12-29T08:25:05.876Z
	private static final String OPENEMS = "io.openems.edge.core.cycle.CycleWorker";

	private long nanos;
	private final Entries sut = new Entries(() -> this.nanos);

	private List<String> add(String logger, String text) {
		return this.sut.of(TIME, "WARN", logger, text, null);
	}

	@Test
	void anEntryNamesTheTimeTheSiteAndTheSource() {
		assertEquals(List.of("2026-12-29T08:25:05.876Z WARN  no-site [CycleWorker] a"), this.add(OPENEMS, "a"));
		this.sut.setSite("site-a");
		assertEquals(List.of("2026-12-29T08:25:05.876Z WARN  site-a [CycleWorker] a"), this.add(OPENEMS, "a"));
	}

	@Test
	void aTextCannotStartALineOfItsOwn() {
		for (var text : List.of("a\nb", "a\r\nb", "a\u2028b", "a\u0085b", "a\u001b[2Kb")) {
			final var lines = this.sut.of(TIME, "INFO", "x", text, new String[] { text });
			assertEquals(2, lines.size());
			for (var line : lines) {
				assertTrue(line.chars().noneMatch(c -> c < ' ' || c == 0x85 || c == 0x2028), line);
			}
			assertTrue(lines.get(1).startsWith("    | "));
		}
	}

	@Test
	void aLoginTokenIsHidden() {
		assertEquals("token ***, end", Entries.clean("token eyJhbGciOi.eyJzdWIi.c2ln, end"));
	}

	@Test
	void aLongTextIsCut() {
		assertEquals("x".repeat(1000) + "... (5000 characters)", Entries.clean("x".repeat(5000)));
		final var lines = this.sut.of(TIME, "INFO", "x", "a", new String[500]);
		assertEquals(62, lines.size());
		assertEquals("    | ... 440 more lines", lines.getLast());
	}

	@Test
	void equalEntriesAreCounted() {
		for (var i = 0; i < 5; i++) {
			assertEquals(1, this.add(OPENEMS, "Failed after " + i + " ms").size());
		}
		for (var i = 5; i < 60; i++) {
			assertTrue(this.add(OPENEMS, "Failed after " + i + " ms").isEmpty());
		}
		assertEquals(1, this.add(OPENEMS, "Something else").size());
		this.nanos += TimeUnit.SECONDS.toNanos(59);
		assertTrue(this.sut.summaries(TIME, false).isEmpty());
		this.nanos += TimeUnit.SECONDS.toNanos(1);
		assertEquals(List.of(
				"2026-12-29T08:25:05.876Z WARN  no-site [CycleWorker] 55 more times in 60 s: Failed after 59 ms"),
				this.sut.summaries(TIME, false));
		// The next minute starts from the beginning
		assertTrue(this.sut.summaries(TIME, true).isEmpty());
		assertEquals(1, this.add(OPENEMS, "Failed after 60 ms").size());
	}

	@Test
	void componentsAndEnerosValuesAreNotMixedUp() {
		for (var i = 0; i < 20; i++) {
			assertEquals(1, this.add(OPENEMS, "[meter" + i + "] failed").size());
			assertEquals(1, this.add("io.eneros.edge.log.EdgeLog", "ess0/SetActivePower is set to " + i).size());
		}
	}

	@Test
	void manyDifferentEntriesDoNotFillTheMemory() {
		for (var i = 0; i < 8; i++) {
			this.add(OPENEMS, "first");
		}
		var summaries = 0;
		for (var i = 0; i < 5000; i++) {
			final var lines = this.add(OPENEMS, "[c" + i + "]");
			assertFalse(lines.isEmpty());
			summaries += lines.size() - 1;
		}
		assertEquals(1, summaries); // the one of the first entry is not lost
	}
}
