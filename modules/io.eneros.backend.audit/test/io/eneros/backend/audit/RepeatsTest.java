package io.eneros.backend.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;

class RepeatsTest {

	private static final Instant T = Instant.parse("2026-12-27T10:00:00Z");

	private final List<String> written = new ArrayList<>();
	private boolean works = true;
	private final Repeats sut = new Repeats((event, count) -> {
		if (this.works) {
			this.written.add(event.operation() + " " + count);
		}
		return this.works;
	});

	private static AuditEvent event(String operation) {
		return new AuditEvent(Type.REQUEST, "u", "e", null, operation, null, Result.REFUSED, null);
	}

	@Test
	void countsEqualEvents() {
		for (var i = 0; i < 1000; i++) {
			this.sut.add(event("a"), T.plusMillis(i));
		}
		this.sut.add(event("b"), T);
		assertEquals(List.of("a 1", "b 1"), this.written);
		this.sut.flush(T.plusSeconds(59), false);
		assertEquals(2, this.written.size());
		this.sut.flush(T.plusSeconds(60), false);
		assertEquals("a 999", this.written.getLast());
		this.sut.add(event("a"), T.plusSeconds(61));
		assertEquals(3, this.written.size());
		this.sut.flush(T.plusSeconds(120), false);
		assertEquals("a 1", this.written.getLast());
		this.sut.flush(T.plusSeconds(180), false);
		this.sut.add(event("a"), T.plusSeconds(181)); // at once again after a quiet minute
		assertEquals(List.of("a 1", "b 1", "a 999", "a 1", "a 1"), this.written);
	}

	@Test
	void limitsDifferentEvents() {
		for (var i = 0; i < 10_000; i++) {
			this.sut.add(event("x" + i), T);
		}
		this.sut.flush(T, true);
		assertEquals(Repeats.MAX_DIFFERENT + 2, this.written.size());
		assertEquals("several " + (10_000 - Repeats.MAX_DIFFERENT - 1), this.written.getLast());
	}

	@Test
	void losesNothingWhenItCannotWrite() {
		this.works = false;
		this.sut.add(event("a"), T);
		this.sut.add(event("a"), T);
		this.sut.flush(T.plusSeconds(60), false);
		assertTrue(this.written.isEmpty());
		this.works = true;
		this.sut.flush(T.plusSeconds(70), false);
		assertEquals(List.of("a 2"), this.written);
	}
}
