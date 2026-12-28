package io.eneros.edge.configstore;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.felix.cm.file.ConfigurationHandler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/**
 * The files of the version store:
 *
 * <ul>
 * <li>{@code state.json}: the active version and the fingerprints of its
 * settings. Replacing this file in one step is what makes a version active.
 * <li>{@code versions.jsonl}: the history of versions.
 * <li>{@code results.jsonl}: the result of each remote update.
 * <li>{@code journal}: the files that an unfinished update has changed, as they
 * were before.
 * </ul>
 */
final class VersionFiles {

	/** The last version, its settings by Component-ID, and what is left to do after a restore. */
	record State(JsonObject version, Map<String, Map<String, String>> settings, Pending pending) {
	}

	/** The update ID, and each changed file as it was before, or null if it is new. */
	record Journal(String updateId, Map<String, Dictionary<?, ?>> before) {
	}

	private final Path folder;
	private final Path state;
	private final Path versions;
	private final Path results;
	private final Path journal;
	private final Path journalList;

	VersionFiles(Path folder) {
		this.folder = folder;
		this.state = folder.resolve("state.json");
		this.versions = folder.resolve("versions.jsonl");
		this.results = folder.resolve("results.jsonl");
		this.journal = folder.resolve("journal");
		this.journalList = this.journal.resolve("list");
	}

	/** Creates the folder. The journal can hold secrets, so only Edge may read it. */
	void open() throws IOException {
		Files.createDirectories(this.journal);
		if (Files.getFileStore(this.folder).supportsFileAttributeView("posix")) {
			Files.setPosixFilePermissions(this.folder, PosixFilePermissions.fromString("rwx------"));
		}
	}

	// ---- state ----

	/** Returns null if there is no state yet. */
	State readState() throws IOException {
		if (!Files.exists(this.state)) {
			return null;
		}
		try {
			final var json = JsonParser.parseString(Files.readString(this.state)).getAsJsonObject();
			final var settings = new TreeMap<String, Map<String, String>>();
			json.getAsJsonObject("settings").entrySet().forEach(component -> {
				final var values = new TreeMap<String, String>();
				component.getValue().getAsJsonObject().entrySet()
						.forEach(s -> values.put(s.getKey(), s.getValue().getAsString()));
				settings.put(component.getKey(), values);
			});
			final var version = json.getAsJsonObject("version");
			version.get("id").getAsString();
			version.get("number").getAsInt();
			return new State(version, settings,
					json.has("pending") ? Pending.from(json.getAsJsonObject("pending")) : Pending.NONE);
		} catch (OpenemsNamedException | RuntimeException e) {
			throw new IOException("state.json is damaged", e);
		}
	}

	void writeState(State s) throws IOException {
		final var settings = new JsonObject();
		s.settings.forEach((id, values) -> {
			final var component = new JsonObject();
			values.forEach(component::addProperty);
			settings.add(id, component);
		});
		final var json = new JsonObject();
		json.add("version", s.version);
		json.add("settings", settings);
		if (!s.pending.items().isEmpty()) {
			json.add("pending", s.pending.toJson());
		}
		this.replace(this.state, json.toString());
	}

	/** Keeps the damaged file for a check by a person. */
	void setStateAside() throws IOException {
		Files.move(this.state, this.folder.resolve("state.damaged.json"), StandardCopyOption.REPLACE_EXISTING);
	}

	// ---- history and results ----

	List<JsonObject> readVersions() throws IOException {
		return read(this.versions);
	}

	void addVersion(JsonObject version) throws IOException {
		append(this.versions, version);
	}

	void replaceVersions(List<JsonObject> all) throws IOException {
		this.replace(this.versions, lines(all));
	}

	List<JsonObject> readResults() throws IOException {
		return read(this.results);
	}

	void addResult(JsonObject result) throws IOException {
		append(this.results, result);
	}

	void replaceResults(List<JsonObject> all) throws IOException {
		this.replace(this.results, lines(all));
	}

	/** Leaves out a line that was cut off when Edge lost power. */
	private static List<JsonObject> read(Path file) throws IOException {
		final var result = new ArrayList<JsonObject>();
		if (Files.exists(file)) {
			for (var line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\n")) {
				try {
					if (JsonParser.parseString(line) instanceof JsonObject o) {
						result.add(o);
					}
				} catch (RuntimeException e) {
					// not a complete line
				}
			}
		}
		return result;
	}

	/** Starts with a line break, so that a line cut off before does not spoil this one. */
	private static void append(Path file, JsonObject line) throws IOException {
		Files.writeString(file, "\n" + line, StandardOpenOption.CREATE, StandardOpenOption.APPEND,
				StandardOpenOption.SYNC);
	}

	private static String lines(List<JsonObject> all) {
		return String.join("\n", all.stream().map(JsonObject::toString).toList());
	}

	// ---- journal ----

	void startJournal(String updateId) throws IOException {
		this.clearJournal();
		append(this.journalList, line("update", updateId));
	}

	/** Notes a file before the update changes it for the first time. */
	void addToJournal(String pid, Dictionary<?, ?> before) throws IOException {
		if (before != null) {
			final var content = new ByteArrayOutputStream();
			ConfigurationHandler.write(content, before);
			Files.write(this.journalFile(pid), content.toByteArray(), StandardOpenOption.CREATE,
					StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
		}
		append(this.journalList, line(before == null ? "new" : "changed", pid));
	}

	/** Takes out a file that was deleted on site, because the delete is kept. */
	void removeFromJournal(String pid) throws IOException {
		append(this.journalList, line("keep", pid));
	}

	private static JsonObject line(String key, String value) {
		final var result = new JsonObject();
		result.addProperty(key, value);
		return result;
	}

	/** Returns null if no update was cut off. */
	Journal readJournal() throws IOException {
		final var lines = read(this.journalList);
		if (lines.isEmpty()) {
			return null;
		}
		String updateId = null;
		final var before = new LinkedHashMap<String, Dictionary<?, ?>>();
		for (var line : lines) {
			if (line.has("update")) {
				updateId = line.get("update").getAsString();
			} else if (line.has("new")) {
				before.put(line.get("new").getAsString(), null);
			} else if (line.has("changed")) {
				final var pid = line.get("changed").getAsString();
				before.put(pid, ConfigurationHandler
						.read(new ByteArrayInputStream(Files.readAllBytes(this.journalFile(pid)))));
			} else if (line.has("keep")) {
				before.remove(line.get("keep").getAsString());
			}
		}
		return new Journal(updateId, before);
	}

	void clearJournal() throws IOException {
		Files.deleteIfExists(this.journalList); // without it, the other files mean nothing
		try (var files = Files.newDirectoryStream(this.journal)) {
			for (var file : files) {
				Files.delete(file);
			}
		}
	}

	private Path journalFile(String pid) {
		return this.journal.resolve(Settings.fingerprint(pid) + ".config");
	}

	// ---- writing ----

	private void replace(Path file, String content) throws IOException {
		final var temporary = this.folder.resolve(file.getFileName() + ".tmp");
		Files.writeString(temporary, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
				StandardOpenOption.WRITE, StandardOpenOption.SYNC);
		Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		try (var directory = FileChannel.open(this.folder)) {
			directory.force(true);
		} catch (IOException e) {
			// Not every system can do this for a folder
		}
	}
}
