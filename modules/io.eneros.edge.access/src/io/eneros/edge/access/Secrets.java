package io.eneros.edge.access;

import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

/**
 * Finds secret values in settings that OpenEMS does not mark as a password. The
 * rules are those of {@code ConfigSecrets} in the directory module on Backend:
 * change both together.
 */
final class Secrets {

	/** Rather one setting too many than a secret that everybody can read. */
	private static final Pattern NAME = Pattern.compile(
			"pass(word|wd|phrase|code)?$|password|secret|token|credential|salt$|pem$|key$|keyforfreeapps|^pin$|^auth$",
			Pattern.CASE_INSENSITIVE);
	/** A user name and password in an address, for example mqtt://user:password@host. */
	private static final Pattern IN_ADDRESS = Pattern.compile("://[^/@\\s\"]+@");
	/** A secret in the query of an address, for example ?token=abc. */
	private static final Pattern IN_QUERY = Pattern
			.compile("[?&;][^=&\\s\"]*(?:pass|secret|token|key|auth)[^=&\\s\"]*=[^&\\s\"]", Pattern.CASE_INSENSITIVE);

	private Secrets() {
	}

	static boolean isSecretName(String name) {
		return NAME.matcher(name).find();
	}

	/** Returns true if the text holds a secret, whatever the name of its setting. */
	static boolean isInText(String text) {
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
