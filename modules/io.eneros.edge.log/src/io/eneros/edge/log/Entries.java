package io.eneros.edge.log;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Gives log entries their form, and counts equal ones. The first few in a minute
 * are written, then only their number. See the Detailed Design Document, section
 * 16.1.
 */
final class Entries {

	static final int WRITTEN_PER_MINUTE = 5;
	private static final long MINUTE_NANOS = 60_000_000_000L;
	private static final int MAX_LENGTH = 1000;
	private static final int MAX_LINES_OF_REPORT = 60;
	/** Different entries that are counted at the same time. */
	private static final int MAX_COUNTED = 1000;

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
			.withZone(ZoneOffset.UTC);
	private static final Pattern TOKEN = Pattern.compile("eyJ[\\w-]+(\\.[\\w-]+)*");
	/** Characters that start a new line in some programs. */
	private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}\\u0085\\u2028\\u2029&&[^\\t]]");
	/** Numbers of their own, bytes of a Modbus message, and object names. */
	private static final Pattern CHANGING = Pattern.compile("\\b(\\d+|[0-9A-F]{2})\\b|@[0-9a-f]+");
	private static final int LENGTH_TO_COMPARE = 200;

	private static final class Count {
		private final String head;
		private final long since;
		private int seen;
		private String last;

		private Count(String head, long since) {
			this.head = head;
			this.since = since;
		}
	}

	private final LongSupplier nanoTime;
	private final Map<String, Count> counts = new LinkedHashMap<>();
	private volatile String site = "";

	Entries(LongSupplier nanoTime) {
		this.nanoTime = nanoTime;
	}

	void setSite(String site) {
		this.site = site;
	}

	/**
	 * Gives an entry its form.
	 *
	 * @param millis the time of the entry
	 * @param level  the level
	 * @param logger the full name of the logger
	 * @param text   the text
	 * @param report the lines of the error report, or null
	 * @return the lines to write. Empty if the entry is only counted
	 */
	List<String> of(long millis, String level, String logger, String text, String[] report) {
		final var clean = clean(text);
		final var head = "%-5s %s [%s] ".formatted(level, this.site.isEmpty() ? "no-site" : clean(this.site),
				logger.substring(logger.lastIndexOf('.') + 1));
		// The numbers in an EnerOS entry are what it tells. In others, they often only count.
		final var key = head + (logger.startsWith("io.eneros.") ? clean
				: CHANGING.matcher(clean.substring(0, Math.min(LENGTH_TO_COMPARE, clean.length()))).replaceAll("#"));
		final var result = new ArrayList<String>();
		synchronized (this.counts) {
			var count = this.counts.get(key);
			if (count == null) {
				if (this.counts.size() >= MAX_COUNTED) {
					final var oldest = this.counts.entrySet().iterator();
					this.addSummary(oldest.next().getValue(), millis, result);
					oldest.remove();
				}
				count = new Count(head, this.nanoTime.getAsLong());
				this.counts.put(key, count);
			}
			count.last = clean;
			if (++count.seen > WRITTEN_PER_MINUTE) {
				return result;
			}
		}
		result.add(TIME.format(Instant.ofEpochMilli(millis)) + " " + head + clean);
		if (report != null) {
			for (var i = 0; i < Math.min(report.length, MAX_LINES_OF_REPORT); i++) {
				result.add("    | " + clean(report[i]));
			}
			if (report.length > MAX_LINES_OF_REPORT) {
				result.add("    | ... " + (report.length - MAX_LINES_OF_REPORT) + " more lines");
			}
		}
		return result;
	}

	/**
	 * Gets the numbers of the entries that were only counted.
	 *
	 * @param millis the time now
	 * @param all    true to end every minute now
	 * @return the lines to write
	 */
	List<String> summaries(long millis, boolean all) {
		final var result = new ArrayList<String>();
		final var now = this.nanoTime.getAsLong();
		synchronized (this.counts) {
			this.counts.values().removeIf(count -> {
				if (!all && now - count.since < MINUTE_NANOS) {
					return false;
				}
				this.addSummary(count, millis, result);
				return true;
			});
		}
		return result;
	}

	private void addSummary(Count count, long millis, List<String> result) {
		final var more = count.seen - WRITTEN_PER_MINUTE;
		if (more > 0) {
			result.add("%s %s%d more times in %d s: %s".formatted(TIME.format(Instant.ofEpochMilli(millis)), count.head,
					more, Math.max(1, (this.nanoTime.getAsLong() - count.since) / 1_000_000_000L), count.last));
		}
	}

	/** Keeps a text on one line, and hides login tokens. */
	static String clean(String text) {
		if (text == null) {
			return "";
		}
		var result = TOKEN.matcher(text).replaceAll("***");
		result = CONTROL.matcher(result.replace("\r", "\\r").replace("\n", "\\n")).replaceAll("?");
		return result.length() <= MAX_LENGTH ? result
				: result.substring(0, MAX_LENGTH) + "... (" + result.length() + " characters)";
	}
}
