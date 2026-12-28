package io.eneros.backend.configdelivery;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The files of one site: one for each update, the last report of Edge, and the
 * history of versions. They never hold a secret.
 */
final class SiteFiles {

	private static final Pattern UPDATE = Pattern.compile("[0-9]{8}\\.json");

	private final Logger log = LoggerFactory.getLogger(SiteFiles.class);
	private final Path folder;
	private final Path updates;
	private final Path report;
	private final Path versions;

	SiteFiles(Path folder) throws IOException {
		this.folder = folder;
		this.updates = folder.resolve("updates");
		this.report = folder.resolve("report.json");
		this.versions = folder.resolve("versions.jsonl");
		Files.createFolder(this.folder);
		Files.createFolder(this.updates);
	}

	/** Reads all updates, the oldest first. */
	List<JsonObject> readUpdates() throws IOException {
		final var result = new ArrayList<JsonObject>();
		try (var files = java.nio.file.Files.list(this.updates)) {
			for (var file : files.filter(f -> UPDATE.matcher(f.getFileName().toString()).matches()).sorted().toList()) {
				try {
					final var update = JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
					update.addProperty("number", Integer.parseInt(file.getFileName().toString().substring(0, 8)));
					SiteUpdates.State.of(update);
					for (var name : List.of("updateId", "author", "authorName", "basedOn", "submittedAt")) {
						update.get(name).getAsString();
					}
					update.getAsJsonArray("operations").size();
					result.add(update);
				} catch (RuntimeException e) {
					// The message of a parse error can hold content of the file
					this.log.error("ALARM: {} cannot be read. This update is not sent", file);
				}
			}
		}
		return result;
	}

	/** The number after the highest one in use, also of a file that cannot be read. */
	int nextNumber() throws IOException {
		try (var files = java.nio.file.Files.list(this.updates)) {
			return 1 + files.map(f -> f.getFileName().toString()).filter(n -> UPDATE.matcher(n).matches())
					.mapToInt(n -> Integer.parseInt(n.substring(0, 8))).max().orElse(0);
		}
	}

	private Path file(JsonObject update) {
		return this.updates.resolve("%08d.json".formatted(update.get("number").getAsInt()));
	}

	void write(JsonObject update) throws IOException {
		Files.replace(this.file(update), update.toString());
	}

	void delete(JsonObject update) throws IOException {
		java.nio.file.Files.deleteIfExists(this.file(update));
	}

	/** Returns the last report, or null if there is none that can be used. Edge sends a new one. */
	JsonObject readReport() {
		try {
			if (java.nio.file.Files.exists(this.report)) {
				final var result = JsonParser.parseString(java.nio.file.Files.readString(this.report))
						.getAsJsonObject();
				result.get("activeVersion").getAsString();
				result.getAsJsonObject("components").size();
				return result;
			}
		} catch (IOException | RuntimeException e) {
			this.log.warn("{} cannot be read. The configuration is read from Edge again", this.report);
		}
		return null;
	}

	void writeReport(JsonObject report) throws IOException {
		Files.replace(this.report, report.toString());
	}

	List<JsonObject> readVersions() throws IOException {
		final var result = new ArrayList<JsonObject>();
		if (!java.nio.file.Files.exists(this.versions)) {
			return result;
		}
		final var content = java.nio.file.Files.readString(this.versions);
		if (!content.isEmpty() && !content.endsWith("\n")) {
			Files.append(this.versions, ""); // a power cut stopped the last write
		}
		for (var line : content.split("\n")) {
			try {
				final var version = JsonParser.parseString(line).getAsJsonObject();
				version.get("id").getAsString();
				result.add(version);
			} catch (RuntimeException e) {
				if (!line.isBlank()) {
					this.log.warn("{} has a line that cannot be read", this.versions);
				}
			}
		}
		return result;
	}

	void addVersions(List<JsonObject> added) throws IOException {
		if (!added.isEmpty()) {
			Files.append(this.versions, String.join("\n", added.stream().map(JsonObject::toString).toList()));
		}
	}

	void replaceVersions(List<JsonObject> all) throws IOException {
		Files.replace(this.versions, String.join("\n", all.stream().map(JsonObject::toString).toList()) + "\n");
	}
}
