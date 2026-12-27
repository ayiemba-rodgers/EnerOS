package io.eneros.backend.audit;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import io.eneros.backend.audit.api.AuditEvent;

/** Counts equal events, so that they take only one record each minute. */
final class Repeats {

	static final Duration WINDOW = Duration.ofMinutes(1);
	/** Different events in one window. More than that are counted together. */
	static final int MAX_DIFFERENT = 200;

	interface Writer {
		/** Writes a record, and returns false if that is not possible now. */
		boolean write(AuditEvent event, int count);
	}

	private static final class Entry {
		private Instant since;
		private int count;
	}

	private final Map<AuditEvent, Entry> entries = new HashMap<>();
	private final Writer writer;

	Repeats(Writer writer) {
		this.writer = writer;
	}

	synchronized void add(AuditEvent event, Instant now) {
		var key = event;
		if (!this.entries.containsKey(key) && this.entries.size() >= MAX_DIFFERENT) {
			key = new AuditEvent(event.type(), null, null, null, "several", null, event.result(), null);
		}
		final var entry = this.entries.get(key);
		if (entry != null) {
			entry.count++;
			return;
		}
		final var created = new Entry();
		created.since = now;
		created.count = this.writer.write(key, 1) ? 0 : 1;
		this.entries.put(key, created);
	}

	/** Writes the counted events of each window that has ended. */
	synchronized void flush(Instant now, boolean all) {
		this.entries.entrySet().removeIf(e -> {
			final var entry = e.getValue();
			if (!all && entry.since.plus(WINDOW).isAfter(now)) {
				return false;
			}
			if (entry.count == 0) {
				return true; // quiet for a whole window
			}
			if (this.writer.write(e.getKey(), entry.count)) {
				entry.count = 0;
				entry.since = now;
			}
			return false;
		});
	}
}
