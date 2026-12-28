package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.utils.JsonUtils;

/**
 * What is left to do after a restore: secrets to enter, and Controllers to
 * release. It never holds a secret. It is stored together with the version, so
 * that both always fit together.
 *
 * @param version the version that the snapshot was made from
 * @param items   the components that are not finished
 */
record Pending(String version, List<Item> items) {

	static final Pending NONE = new Pending("", List.of());

	/**
	 * One component.
	 *
	 * @param type    the component type
	 * @param id      the Component-ID
	 * @param isOn    true if the component was switched on in the snapshot
	 * @param isHeld  true if it is a Controller that waits for its release
	 * @param missing the secrets that were missing at the restore
	 * @param waiting the settings of a component that cannot be switched off. They are
	 *                applied together with its secrets. Otherwise null
	 */
	record Item(String type, String id, boolean isOn, boolean isHeld, Set<String> missing,
			Snapshot.Component waiting) {

		private boolean isFor(String pid, Dictionary<?, ?> file) {
			return this.type.equals(Snapshot.typeOf(pid, file)) && this.id.equals(Settings.id(pid, file));
		}

		Set<String> stillMissing(Dictionary<?, ?> file) {
			final var result = new TreeSet<String>();
			for (var name : this.missing) {
				if (file == null || Value.isEmpty(file.get(name))) {
					result.add(name);
				}
			}
			return result;
		}
	}

	/** An item with its configuration file as it is now. The file is null if there is none. */
	record Open(Item item, String pid, Dictionary<String, Object> file) {

		Set<String> missing() {
			return this.item.stillMissing(this.file);
		}
	}

	static boolean isOn(Dictionary<?, ?> file) {
		return !Boolean.FALSE.equals(file.get("enabled")) && !"false".equals(file.get("enabled"));
	}

	/**
	 * Leaves out what a user has finished with an ordinary change.
	 *
	 * @param files all configuration files by PID
	 * @return the open items
	 */
	List<Open> open(Map<String, Dictionary<String, Object>> files) {
		final var result = new ArrayList<Open>();
		for (var item : this.items) {
			final var file = files.entrySet().stream().filter(f -> item.isFor(f.getKey(), f.getValue())).findFirst()
					.orElse(null);
			if (item.waiting != null) {
				result.add(new Open(item, file == null ? null : file.getKey(), file == null ? null : file.getValue()));
			} else if (file != null && !isOn(file.getValue())
					&& (item.isOn || !item.stillMissing(file.getValue()).isEmpty())) {
				result.add(new Open(item, file.getKey(), file.getValue()));
			}
		}
		return result;
	}

	/** Returns the secrets that this file still needs, although it is switched on. */
	Set<String> missingFor(String pid, Dictionary<?, ?> file) {
		return isOn(file)
				? this.items.stream().filter(i -> i.waiting == null && i.isFor(pid, file)).findFirst()
						.map(i -> i.stillMissing(file)).orElse(Set.of())
				: Set.of();
	}

	/** Describes the open items for a user, or returns null if there are none. */
	JsonObject describe(List<Open> open) {
		if (open.isEmpty()) {
			return null;
		}
		final var controllers = new JsonArray();
		final var secrets = new JsonArray();
		for (var o : open) {
			if (o.item.isHeld) {
				controllers.add(o.item.id);
			}
			for (var name : o.missing()) {
				final var secret = new JsonObject();
				secret.addProperty("component", o.item.id);
				secret.addProperty("setting", name);
				secrets.add(secret);
			}
		}
		final var result = new JsonObject();
		result.addProperty("snapshotVersion", this.version);
		result.add("controllersOff", controllers);
		result.add("missingSecrets", secrets);
		return result;
	}

	JsonObject toJson() {
		final var list = new JsonArray();
		for (var item : this.items) {
			final var json = new JsonObject();
			json.addProperty("type", item.type);
			json.addProperty("id", item.id);
			json.addProperty("isOn", item.isOn);
			json.addProperty("isHeld", item.isHeld);
			final var missing = new JsonArray();
			item.missing.forEach(missing::add);
			json.add("missing", missing);
			if (item.waiting != null) {
				json.add("waiting", Snapshot.toJson(item.waiting));
			}
			list.add(json);
		}
		final var result = new JsonObject();
		result.addProperty("version", this.version);
		result.add("items", list);
		return result;
	}

	static Pending from(JsonObject json) throws OpenemsNamedException {
		final var items = new ArrayList<Item>();
		for (var element : JsonUtils.getAsJsonArray(json, "items")) {
			final var item = JsonUtils.getAsJsonObject(element);
			final var missing = new TreeSet<String>();
			for (var name : JsonUtils.getAsJsonArray(item, "missing")) {
				missing.add(JsonUtils.getAsString(name));
			}
			items.add(new Item(JsonUtils.getAsString(item, "type"), JsonUtils.getAsString(item, "id"),
					JsonUtils.getAsBoolean(item, "isOn"), JsonUtils.getAsBoolean(item, "isHeld"), missing,
					item.has("waiting") ? Snapshot.componentFrom(JsonUtils.getAsJsonObject(item, "waiting")) : null));
		}
		return new Pending(JsonUtils.getAsString(json, "version"), items);
	}
}
