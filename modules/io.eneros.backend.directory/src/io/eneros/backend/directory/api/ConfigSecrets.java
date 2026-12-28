package io.eneros.backend.directory.api;

import java.util.Map;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import io.openems.common.types.EdgeConfig;

/**
 * Hides secret values in the configuration that an Edge sends. OpenEMS hides only
 * the settings that are marked as a password, and some modules do not mark
 * theirs.
 */
public final class ConfigSecrets {

	/** The text that OpenEMS uses for a hidden password. */
	public static final String HIDDEN = "xxx";

	/** Rather one setting too many than a secret that everybody can read. */
	private static final Pattern NAME = Pattern.compile(
			"pass(word|wd|phrase|code)?$|password|secret|token|credential|salt$|pem$|key$|keyforfreeapps|^pin$|^auth$",
			Pattern.CASE_INSENSITIVE);
	/** A user name and password in an address, for example mqtt://user:password@host. */
	private static final Pattern IN_ADDRESS = Pattern.compile("(://)[^/@\\s\"]+@");
	/** A secret in the query of an address, for example ?token=abc. */
	private static final Pattern IN_QUERY = Pattern.compile(
			"([?&;][^=&\\s\"]*(?:pass|secret|token|key|auth)[^=&\\s\"]*=)[^&\\s\"]+", Pattern.CASE_INSENSITIVE);

	private ConfigSecrets() {
	}

	/**
	 * Changes the configuration in place, so that nobody receives the original.
	 * OpenEMS keeps the received JSON, which it sends to the UI, and a parsed copy.
	 * Both are changed.
	 *
	 * @param config the configuration
	 */
	public static void hide(EdgeConfig config) {
		final var json = config.toJson();
		if (json.has("components")) {
			json.add("components", clean("components", json.get("components")));
		}
		config.getComponents().values().forEach(c -> hide(c.getProperties()));
	}

	/**
	 * Changes the settings in place.
	 *
	 * @param properties the name and value of each setting
	 */
	public static void hide(Map<String, JsonElement> properties) {
		properties.replaceAll(ConfigSecrets::clean);
	}

	/**
	 * Checks if a setting holds a secret, going by its name and value. A setting that
	 * only its component type marks as a password is not found here.
	 *
	 * @param name  the name of the setting
	 * @param value its value
	 * @return true if so
	 */
	public static boolean holdsSecret(String name, JsonElement value) {
		if (value.isJsonObject()) {
			return value.getAsJsonObject().entrySet().stream().anyMatch(e -> holdsSecret(e.getKey(), e.getValue()));
		}
		if (value.isJsonArray()) {
			return value.getAsJsonArray().asList().stream().anyMatch(e -> holdsSecret(name, e));
		}
		if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() && !isSecret(name)
				&& (value.getAsString().startsWith("{") || value.getAsString().startsWith("["))) {
			try {
				return holdsSecret(name, JsonParser.parseString(value.getAsString()));
			} catch (RuntimeException e) {
				// not JSON
			}
		}
		return !clean(name, value).equals(value);
	}

	private static JsonElement clean(String name, JsonElement value) {
		if (value.isJsonObject()) {
			final var result = new JsonObject();
			value.getAsJsonObject().entrySet().forEach(e -> result.add(e.getKey(), clean(e.getKey(), e.getValue())));
			return result;
		}
		if (value.isJsonArray()) {
			final var result = new JsonArray();
			value.getAsJsonArray().forEach(e -> result.add(clean(name, e)));
			return result;
		}
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			return value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() && isSecret(name)
					? new JsonPrimitive(HIDDEN)
					: value;
		}
		final var text = value.getAsString();
		if (isSecret(name)) {
			return text.isEmpty() ? value : new JsonPrimitive(HIDDEN);
		}
		if (text.startsWith("{") || text.startsWith("[")) {
			// Some settings hold JSON as text, for example the list of apps
			try {
				return new JsonPrimitive(clean(name, JsonParser.parseString(text)).toString());
			} catch (RuntimeException e) {
				// not JSON
			}
		}
		return new JsonPrimitive(IN_QUERY.matcher(IN_ADDRESS.matcher(text).replaceAll("$1" + HIDDEN + "@"))
				.replaceAll("$1" + HIDDEN));
	}

	static boolean isSecret(String name) {
		return NAME.matcher(name).find();
	}
}
