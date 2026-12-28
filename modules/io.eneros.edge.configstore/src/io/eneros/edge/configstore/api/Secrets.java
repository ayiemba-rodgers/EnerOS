package io.eneros.edge.configstore.api;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

/**
 * Finds secret values in settings that OpenEMS does not mark as a password. The
 * rules are those of {@code ConfigSecrets} in the directory module on Backend:
 * change both together.
 */
public final class Secrets {

	/** Rather one setting too many than a secret that everybody can read. */
	private static final Pattern NAME = Pattern.compile(
			"pass(word|wd|phrase|code)?$|password|secret|token|credential|salt$|pem$|key$|keyforfreeapps|^pin$|^auth$",
			Pattern.CASE_INSENSITIVE);
	/** A user name and password in an address, for example mqtt://user:password@host. */
	private static final Pattern IN_ADDRESS = Pattern.compile("://[^/@\\s\"]+@");
	/** A secret in the query of an address, for example ?token=abc. */
	private static final Pattern IN_QUERY = Pattern
			.compile("[?&;][^=&\\s\"]*(?:pass|secret|token|key|auth)[^=&\\s\"]*=[^&\\s\"]", Pattern.CASE_INSENSITIVE);

	private static final Pattern IN_QUERY_VALUE = Pattern.compile(
			"[?&;][^=&\\s\"]*(?:pass|secret|token|key|auth)[^=&\\s\"]*=([^&\\s\"]+)", Pattern.CASE_INSENSITIVE);

	private Secrets() {
	}

	/**
	 * Returns true if a setting with this name holds a secret.
	 *
	 * @param name the name of the setting
	 * @return true if so
	 */
	public static boolean isSecretName(String name) {
		return NAME.matcher(name).find();
	}

	/**
	 * Returns true if the text holds a secret, whatever the name of its setting.
	 *
	 * @param text the value
	 * @return true if so
	 */
	public static boolean isInText(String text) {
		if (IN_ADDRESS.matcher(text).find() || IN_QUERY.matcher(text).find()) {
			return true;
		}
		if (text.startsWith("{") || text.startsWith("[")) {
			// Some settings hold JSON as text, for example the list of apps
			try {
				return isInJson(JsonParser.parseString(text));
			} catch (RuntimeException e) {
				return false; // not JSON
			}
		}
		return false;
	}

	/**
	 * Gets the secrets that {@link #isInText(String)} finds, without the text around
	 * them.
	 *
	 * @param text the value
	 * @return the secrets
	 */
	public static List<String> findInText(String text) {
		final var result = new ArrayList<String>();
		IN_ADDRESS.matcher(text).results().map(m -> m.group())
				.map(m -> m.substring(m.indexOf("://") + 3, m.length() - 1))
				.forEach(m -> result.add(m.substring(m.indexOf(':') + 1)));
		IN_QUERY_VALUE.matcher(text).results().forEach(m -> result.add(m.group(1)));
		if (text.startsWith("{") || text.startsWith("[")) {
			try {
				addFromJson(result, JsonParser.parseString(text), false);
			} catch (RuntimeException e) {
				// not JSON
			}
		}
		return result;
	}

	private static void addFromJson(List<String> result, JsonElement json, boolean isSecret) {
		if (json.isJsonObject()) {
			json.getAsJsonObject().entrySet()
					.forEach(e -> addFromJson(result, e.getValue(), isSecretName(e.getKey()) && !e.getValue().isJsonObject()));
		} else if (json.isJsonArray()) {
			json.getAsJsonArray().forEach(e -> addFromJson(result, e, isSecret));
		} else if (isValue(json)) {
			if (isSecret) {
				result.add(json.getAsString());
			} else if (json.getAsJsonPrimitive().isString()) {
				result.addAll(findInText(json.getAsString()));
			}
		}
	}

	private static boolean isInJson(JsonElement json) {
		if (json.isJsonObject()) {
			return json.getAsJsonObject().entrySet().stream()
					.anyMatch(e -> isSecretName(e.getKey()) && isValue(e.getValue()) || isInJson(e.getValue()));
		}
		if (json.isJsonArray()) {
			return json.getAsJsonArray().asList().stream().anyMatch(Secrets::isInJson);
		}
		return json.isJsonPrimitive() && json.getAsJsonPrimitive().isString() && isInText(json.getAsString());
	}

	private static boolean isValue(JsonElement json) {
		if (json.isJsonArray()) {
			return json.getAsJsonArray().asList().stream().anyMatch(Secrets::isValue);
		}
		return json.isJsonPrimitive() && !json.getAsJsonPrimitive().isBoolean() && !json.getAsString().isEmpty();
	}
}
