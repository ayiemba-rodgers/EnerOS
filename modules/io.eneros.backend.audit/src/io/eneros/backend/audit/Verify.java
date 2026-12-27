package io.eneros.backend.audit;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Checks the audit files from the command line, also on a copy or a backup. Uses
 * no other library. Started by {@code openems/verify-audit.sh}.
 */
public final class Verify {

	private Verify() {
	}

	/**
	 * Checks the audit files.
	 *
	 * @param args the folder, and optionally reference values as number:hash
	 */
	public static void main(String[] args) {
		System.exit(run(args));
	}

	static int run(String... args) {
		final Map<Long, String> reference = new TreeMap<>();
		try {
			for (var i = 1; i < args.length; i++) {
				final var parts = args[i].split(":");
				if (parts.length != 2 || !parts[1].matches("[0-9a-f]{64}")) {
					throw new IllegalArgumentException("A reference value has the form number:hash");
				}
				reference.put(Long.valueOf(parts[0]), parts[1]);
			}
			final var report = Chain.verify(Path.of(args[0]), reference);
			if (report.problem() != null) {
				System.out.println("FAILED: " + report.problem());
				return 1;
			}
			if (report.records() == 0) {
				System.out.println("FAILED: There are no records");
				return 1;
			}
			System.out.println("OK: " + report.records() + " records, " + report.first() + " to " + report.last());
			System.out.println("Reference value: " + report.last() + ":" + report.lastHash());
			return 0;
		} catch (IOException | IllegalArgumentException e) {
			System.out.println("FAILED: " + e.getMessage());
			return 2;
		}
	}
}
