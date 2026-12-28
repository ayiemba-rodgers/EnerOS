package io.eneros.backend.configdelivery;

import java.util.List;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.eneros.backend.directory.api.ConfigSecrets;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * Checks configuration snapshots and templates, and the secrets that are entered after a
 * restore. Edge checks both as well. Backend knows the site, which Edge does
 * not, and tells the user about a mistake at once.
 */
final class SnapshotCheck {

	static final int MAX_LENGTH = 1024 * 1024;

	private SnapshotCheck() {
	}

	/** Makes sure that no secret leaves Backend in a snapshot, or comes back in one. */
	static void refuseSecrets(JsonObject snapshot) throws OpenemsNamedException {
		final var found = new TreeSet<String>();
		for (var component : JsonUtils.getAsJsonArray(snapshot, "components")) {
			for (var setting : JsonUtils.getAsJsonObject(component, "settings").entrySet()) {
				if (ConfigSecrets.holdsSecret(setting.getKey(), setting.getValue())) {
					found.add(setting.getKey() + " of " + JsonUtils.getAsString(component, "id"));
				}
			}
		}
		if (!found.isEmpty()) {
			throw new OpenemsException("The snapshot holds a secret in these settings: " + found);
		}
	}

	private static boolean isTemplate(JsonObject json) {
		return json.has("kind") && json.get("kind").isJsonPrimitive() && json.get("kind").getAsString().equals("template");
	}

	/** Returns a copy for Edge. Only known fields are taken over. */
	static JsonObject marks(JsonObject params) throws OpenemsNamedException {
		final var result = new JsonObject();
		for (var name : List.of("mark", "unmark")) {
			if (params.has(name)) {
				final var list = new JsonArray();
				for (var element : JsonUtils.getAsJsonArray(params, name)) {
					list.add(setting(element));
				}
				result.add(name, list);
			}
		}
		if (result.toString().length() > MAX_LENGTH) {
			throw new OpenemsException("The lists are too long");
		}
		return result;
	}

	private static JsonObject setting(JsonElement element) throws OpenemsNamedException {
		final var result = new JsonObject();
		result.addProperty("component", JsonUtils.getAsString(element, "component"));
		result.addProperty("setting", JsonUtils.getAsString(element, "setting"));
		return result;
	}

	/** Returns a copy for Edge. A template can come from any site. */
	static JsonObject load(JsonObject params) throws OpenemsNamedException {
		final var template = JsonUtils.getAsJsonObject(params, "template");
		if (!isTemplate(template)) {
			throw new OpenemsException("This is not a template. Make one from the site first");
		}
		JsonUtils.getAsString(template, "version");
		refuseSecrets(template);
		final var values = new JsonArray();
		for (var element : JsonUtils.getAsJsonArray(params, "values")) {
			final var value = setting(element);
			final var content = JsonUtils.getSubElement(element, "value");
			final var name = value.get("setting").getAsString();
			// The type of the component can mark more settings as a secret. Edge checks this
			if (Operations.isMasked(content) || ConfigSecrets.holdsSecret(name, content)) {
				throw new OpenemsException("The value for " + name + " of " + value.get("component").getAsString()
						+ " holds a secret. Enter secrets after the template is loaded");
			}
			value.add("value", content);
			values.add(value);
		}
		final var result = new JsonObject();
		result.add("template", template.deepCopy());
		result.add("values", values);
		if (result.toString().length() > MAX_LENGTH) {
			throw new OpenemsException("The template is too long");
		}
		return result;
	}

	/** Returns a copy for Edge. */
	static JsonObject restore(JsonObject params, String edgeId) throws OpenemsNamedException {
		final var snapshot = JsonUtils.getAsJsonObject(params, "snapshot");
		if (isTemplate(snapshot)) {
			throw new OpenemsException("This is a template and not a snapshot. Load it with the values of the site");
		}
		if (snapshot.toString().length() > MAX_LENGTH) {
			throw new OpenemsException("The snapshot is too long");
		}
		if (!snapshot.has("edgeId") || !edgeId.equals(JsonUtils.getAsString(snapshot, "edgeId"))) {
			throw new OpenemsException("The snapshot was not made from this site");
		}
		JsonUtils.getAsString(snapshot, "version");
		refuseSecrets(snapshot);
		final var result = new JsonObject();
		result.add("snapshot", snapshot.deepCopy());
		return result;
	}

	/** Returns a copy for Edge. Only known fields are taken over. */
	static JsonObject secrets(JsonObject params) throws OpenemsNamedException {
		final var list = new JsonArray();
		for (var element : JsonUtils.getAsJsonArray(params, "secrets")) {
			final var name = JsonUtils.getAsString(element, "setting") + " of "
					+ JsonUtils.getAsString(element, "component");
			final var value = JsonUtils.getSubElement(element, "value");
			if (isEmpty(value)) {
				throw new OpenemsException("The secret " + name + " is empty");
			}
			if (Operations.isMasked(value)) {
				throw new OpenemsException("The secret " + name + " is a hidden value instead of the real one");
			}
			final var secret = new JsonObject();
			secret.addProperty("component", JsonUtils.getAsString(element, "component"));
			secret.addProperty("setting", JsonUtils.getAsString(element, "setting"));
			secret.add("value", value);
			list.add(secret);
		}
		if (list.toString().length() > MAX_LENGTH) {
			throw new OpenemsException("The secrets are too long");
		}
		final var result = new JsonObject();
		result.add("secrets", list);
		return result;
	}

	private static boolean isEmpty(JsonElement value) {
		return Operations.isEmpty(value)
				|| value.isJsonArray() && value.getAsJsonArray().asList().stream().allMatch(SnapshotCheck::isEmpty);
	}

	/** Names the secrets for the audit record, without their values. */
	static String names(JsonObject params) {
		final var result = new TreeSet<String>();
		params.getAsJsonArray("secrets").forEach(s -> result.add(
				s.getAsJsonObject().get("component").getAsString() + "/" + s.getAsJsonObject().get("setting").getAsString()));
		final var text = String.join(", ", result);
		return text.length() > 500 ? text.substring(0, 500) : text;
	}
}
