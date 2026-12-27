package io.eneros.backend.audit;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The format of the audit files: one file for each month and one record on each
 * line. Each record holds its number and the SHA-256 hash of the line before it,
 * also across files.
 */
final class Chain {

	/** The hash before the very first record. */
	static final String START = "0".repeat(64);

	private static final Pattern LINE = Pattern.compile("\\{\"seq\":([0-9]{1,18}),\"prev\":\"([0-9a-f]{64})\",.*\\}");
	private static final String PREFIX = "audit-";
	private static final String SUFFIX = ".jsonl";

	/** The place of a record in the chain. */
	record Link(long seq, String prev) {
	}

	private Chain() {
	}

	static String fileName(YearMonth month) {
		return PREFIX + month + SUFFIX;
	}

	/** Gets the audit files, oldest first. */
	static TreeMap<YearMonth, Path> files(Path folder) throws IOException {
		final var result = new TreeMap<YearMonth, Path>();
		try (var files = Files.newDirectoryStream(folder, PREFIX + "*" + SUFFIX)) {
			for (var file : files) {
				final var name = file.getFileName().toString();
				try {
					result.put(YearMonth.parse(name.substring(PREFIX.length(), name.length() - SUFFIX.length())), file);
				} catch (DateTimeParseException e) {
					// not an audit file
				}
			}
		}
		return result;
	}

	/** Reads the place of a record, or returns null if the line is not a record. */
	static Link parse(String line) {
		final var m = LINE.matcher(line);
		return m.matches() ? new Link(Long.parseLong(m.group(1)), m.group(2)) : null;
	}

	static String hash(String line) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(line.getBytes(UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** What {@link #verify} found. */
	record Report(long records, long first, long last, String lastHash, String problem) {
	}

	/**
	 * Checks all files. Stops at the first problem.
	 *
	 * @param folder    the folder of the audit files
	 * @param reference numbers and hashes that were noted earlier
	 * @return the {@link Report}
	 * @throws IOException if a file cannot be read
	 */
	static Report verify(Path folder, Map<Long, String> reference) throws IOException {
		var records = 0L;
		var first = 0L;
		var seq = 0L;
		var hash = START;
		final var open = new TreeMap<>(reference);
		for (var file : files(folder).values()) {
			var number = 0;
			try (var reader = Files.newBufferedReader(file)) {
				for (var line = reader.readLine(); line != null; line = reader.readLine()) {
					number++;
					final var place = file.getFileName() + ", line " + number;
					final var link = parse(line);
					if (link == null) {
						return new Report(records, first, seq, hash, place + " is not a valid record");
					}
					if (records == 0) {
						// Older files can be deleted, but the first record of all has a fixed start
						if (link.seq < 1 || link.seq == 1 != START.equals(link.prev)) {
							return new Report(records, first, seq, hash, place + " is not a valid start");
						}
						first = link.seq;
					} else if (link.seq != seq + 1 || !link.prev.equals(hash)) {
						return new Report(records, first, seq, hash,
								place + " does not follow the record before it. One of them was changed, added, or deleted");
					}
					seq = link.seq;
					hash = hash(line);
					records++;
					final var expected = open.remove(seq);
					if (expected != null && !expected.equals(hash)) {
						return new Report(records, first, seq, hash,
								place + " differs from the reference value. The records up to it were changed");
					}
				}
			}
		}
		if (!open.isEmpty()) {
			final var missing = open.firstKey();
			return new Report(records, first, seq, hash, "Record " + missing + " of the reference value is missing. "
					+ (missing < first ? "It is older than the oldest file" : "Records at the end were deleted"));
		}
		return new Report(records, first, seq, hash, null);
	}
}
