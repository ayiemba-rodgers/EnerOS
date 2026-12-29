package io.eneros.edge.limits;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Keeps the trips on the disk, so that a restart does not release an asset. */
final class TripStore {

	/** When an asset has tripped, in UTC, and which Channels showed it. */
	record Trip(String since, String signals) {
	}

	private final Path file;

	TripStore(Path folder) {
		this.file = folder.resolve("trips.json");
	}

	/** Returns the trips by the ID of their limit. A missing file means that there is none. */
	Map<String, Trip> read() throws IOException {
		final var result = new TreeMap<String, Trip>();
		if (!Files.exists(this.file)) {
			return result;
		}
		try {
			JsonParser.parseString(Files.readString(this.file)).getAsJsonObject().getAsJsonObject("trips").entrySet()
					.forEach(e -> {
						final var trip = e.getValue().getAsJsonObject();
						result.put(e.getKey(),
								new Trip(trip.get("since").getAsString(), trip.get("signals").getAsString()));
					});
			return result;
		} catch (RuntimeException e) {
			throw new IOException("trips.json is damaged", e);
		}
	}

	/** Replaces the file in one step. */
	void write(Map<String, Trip> trips) throws IOException {
		final var all = new JsonObject();
		trips.forEach((id, trip) -> {
			final var json = new JsonObject();
			json.addProperty("since", trip.since());
			json.addProperty("signals", trip.signals());
			all.add(id, json);
		});
		final var content = new JsonObject();
		content.add("trips", all);
		final var folder = this.file.getParent();
		Files.createDirectories(folder);
		final var temporary = folder.resolve("trips.json.tmp");
		Files.writeString(temporary, content.toString(), StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
		Files.move(temporary, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		try (var directory = FileChannel.open(folder)) {
			directory.force(true);
		} catch (IOException e) {
			// Not every system can do this for a folder
		}
	}
}
