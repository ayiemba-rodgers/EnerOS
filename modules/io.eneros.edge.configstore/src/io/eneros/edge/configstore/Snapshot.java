package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import io.eneros.edge.configstore.api.Secrets;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * The configuration of a site without its secrets. It names each secret that the
 * site needs. See the Detailed Design Document, section 6.4.
 *
 * @param version    the configuration version it was made from
 * @param components the components, in a fixed order
 */
record Snapshot(String version, List<Component> components) {

	static final int FORMAT = 1;

	/** A shorter secret, such as "admin", is also an ordinary word. */
	private static final int MIN_LENGTH_TO_FIND = 6;

	/**
	 * One configuration file.
	 *
	 * @param type      the component type, or the name of a file that can exist only
	 *                  once
	 * @param isFactory false if the file can exist only once
	 * @param id        the Component-ID, or the PID if there is none
	 * @param settings  the settings, without secrets
	 * @param secrets   the names of the settings that hold a secret
	 */
	record Component(String type, boolean isFactory, String id, Map<String, Object> settings, Set<String> secrets) {

		String key() {
			return this.type + "|" + (this.isFactory ? this.id : "");
		}

		private JsonObject toJson() {
			final var values = new JsonObject();
			final var valueTypes = new JsonObject();
			this.settings.forEach((name, value) -> {
				values.add(name, Value.toJson(value));
				final var type = Value.typeOf(value);
				if (type != null) {
					valueTypes.addProperty(name, type);
				}
			});
			final var result = new JsonObject();
			result.addProperty("id", this.id);
			result.addProperty("type", this.type);
			result.addProperty("single", !this.isFactory);
			result.add("settings", values);
			result.add("valueTypes", valueTypes);
			final var names = new JsonArray();
			this.secrets.forEach(names::add);
			result.add("secrets", names);
			return result;
		}

		private static Component from(JsonObject json) throws OpenemsNamedException {
			final var id = JsonUtils.getAsString(json, "id");
			final var valueTypes = JsonUtils.getAsJsonObject(json, "valueTypes");
			final var settings = new TreeMap<String, Object>();
			for (var e : JsonUtils.getAsJsonObject(json, "settings").entrySet()) {
				if (!e.getValue().isJsonNull()) {
					settings.put(e.getKey(), Value.read(e.getValue(),
							valueTypes.has(e.getKey()) ? JsonUtils.getAsString(valueTypes, e.getKey()) : null));
				}
			}
			final var secrets = new TreeSet<String>();
			for (var name : JsonUtils.getAsJsonArray(json, "secrets")) {
				secrets.add(JsonUtils.getAsString(name));
			}
			return new Component(JsonUtils.getAsString(json, "type"), !JsonUtils.getAsBoolean(json, "single"), id,
					settings, secrets);
		}
	}

	static String typeOf(String pid, Dictionary<?, ?> properties) {
		return properties.get("service.factoryPid") instanceof String type ? type : pid;
	}

	/**
	 * Makes a snapshot.
	 *
	 * @param version the active version
	 * @param files   the configuration files by PID
	 * @param types   the component types
	 * @return the {@link Snapshot}
	 * @throws OpenemsException if a secret would appear in it. The message names the
	 *                          settings, not their values
	 */
	static Snapshot of(String version, Map<String, Dictionary<String, Object>> files, ComponentTypes types)
			throws OpenemsException {
		final var components = new ArrayList<Component>();
		final var secretValues = new HashSet<String>();
		final var unknown = new TreeSet<String>();
		new TreeMap<>(files).forEach((pid, properties) -> {
			final var type = typeOf(pid, properties);
			final var isFactory = properties.get("service.factoryPid") != null;
			final var id = Settings.id(pid, properties);
			final var known = types.get(type);
			if (known == null && isFactory) {
				unknown.add(id + " (" + type + ")"); // its passwords are not known
				return;
			}
			final var settings = new TreeMap<String, Object>();
			final var secrets = new TreeSet<String>();
			for (var name : Settings.names(pid, properties)) {
				final var value = properties.get(name);
				if (isSecret(known, name, value)) {
					secrets.add(name);
					secretValues.addAll(secretsIn(known, name, value));
				} else {
					settings.put(name, value);
				}
			}
			components.add(new Component(type, isFactory, id, settings, secrets));
		});
		final var ids = new HashSet<String>();
		for (var component : components) {
			if (!ids.add(component.id)) {
				throw new OpenemsException("The component ID " + component.id + " is used twice. Delete one of the two");
			}
		}
		if (!unknown.isEmpty()) {
			throw new OpenemsException("The export is blocked, because this Edge does not know the type of " + unknown
					+ ", and so cannot tell which of its settings are secret");
		}
		components.sort((a, b) -> a.key().compareTo(b.key()));

		// A known secret can also stand in another setting, for example in a name
		secretValues.removeIf(s -> s.length() < MIN_LENGTH_TO_FIND);
		final var revealing = new TreeSet<String>();
		for (var component : components) {
			component.settings.forEach((name, value) -> {
				if (Value.texts(value).stream().anyMatch(t -> secretValues.stream().anyMatch(t::contains))) {
					revealing.add(name + " of " + component.id);
				}
			});
		}
		if (!revealing.isEmpty()) {
			throw new OpenemsException("The export is blocked, because these settings show a secret: " + revealing);
		}
		return new Snapshot(version, components);
	}

	private static boolean isSecret(ComponentTypes.Type type, String name, Object value) {
		if (value instanceof Boolean || Value.isEmpty(value)) {
			return false;
		}
		return isSecretField(type, name) || Value.texts(value).stream().anyMatch(Secrets::isInText);
	}

	private static boolean isSecretField(ComponentTypes.Type type, String name) {
		return Secrets.isSecretName(name) || type != null && type.passwords().contains(name.toLowerCase());
	}

	private static List<String> secretsIn(ComponentTypes.Type type, String name, Object value) {
		final var texts = Value.texts(value);
		return isSecretField(type, name) ? texts
				: texts.stream().flatMap(t -> Secrets.findInText(t).stream()).toList();
	}

	JsonObject toJson() {
		final var list = new JsonArray();
		this.components.forEach(c -> list.add(c.toJson()));
		final var result = new JsonObject();
		result.addProperty("format", FORMAT);
		result.addProperty("version", this.version);
		result.add("components", list);
		return result;
	}

	/**
	 * Reads a snapshot and checks it before anything is changed.
	 *
	 * @param json  the JSON
	 * @param types the component types
	 * @return the {@link Snapshot}
	 * @throws OpenemsNamedException if it cannot be restored on this Edge
	 */
	static Snapshot from(JsonObject json, ComponentTypes types) throws OpenemsNamedException {
		if (Template.isTemplate(json)) {
			throw new OpenemsException("This is a template and not a snapshot. Load it with the values of the site");
		}
		if (JsonUtils.getAsInt(json, "format") != FORMAT) {
			throw new OpenemsException("The snapshot has a format that this Edge does not know");
		}
		final var components = new ArrayList<Component>();
		final var keys = new HashSet<String>();
		final var ids = new HashSet<String>();
		for (var element : JsonUtils.getAsJsonArray(json, "components")) {
			final var component = Component.from(JsonUtils.getAsJsonObject(element));
			final var type = types.get(component.type);
			if (type == null && component.isFactory) {
				throw new OpenemsException("The component type " + component.type + " does not exist");
			}
			if (component.id.isBlank() || !ids.add(component.id) || !keys.add(component.key())) {
				throw new OpenemsException("The component ID " + component.id + " is missing or used twice");
			}
			for (var setting : component.settings.entrySet()) {
				if (isSecret(type, setting.getKey(), setting.getValue())) {
					throw new OpenemsException("The snapshot holds a value for the secret " + setting.getKey() + " of "
							+ component.id + ". Enter secrets after the restore instead");
				}
				if (setting.getKey().startsWith("service.") || setting.getKey().startsWith("_")) {
					throw new OpenemsException(
							"The snapshot holds " + setting.getKey() + " of " + component.id + ", which is no setting");
				}
				if (component.secrets.contains(setting.getKey())) {
					throw new OpenemsException(
							"The snapshot names " + setting.getKey() + " of " + component.id + " as a secret and holds it");
				}
			}
			components.add(component);
		}
		if (components.isEmpty()) {
			throw new OpenemsException("The snapshot holds no component");
		}
		return new Snapshot(JsonUtils.getAsString(json, "version"), components);
	}

	static JsonObject toJson(Component component) {
		return component.toJson();
	}

	static Component componentFrom(JsonObject json) throws OpenemsNamedException {
		return Component.from(json);
	}
}
