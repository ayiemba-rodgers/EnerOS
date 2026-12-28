package io.eneros.backend.configdelivery;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.eneros.backend.directory.api.ConfigSecrets;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * The changes in an update. Only known fields are taken over, so that nothing
 * else can reach the disk or an Edge.
 *
 * @param all           the changes
 * @param withoutSecret the changes with every secret hidden
 * @param secret        why the update cannot be stored, or null if it can
 */
record Operations(JsonArray all, JsonArray withoutSecret, String secret) {

	static final int MAX_LENGTH = 256 * 1024;

	/** What Backend knows about the component types of an Edge. */
	interface Types {
		/** Returns the type of a component, or null if it is not known. */
		String ofComponent(String componentId);

		/** Returns the settings that hold a password, in lower case, or empty if the type is not known. */
		Optional<Set<String>> passwordsOf(String type);
	}

	static Operations from(JsonElement operations, Types types) throws OpenemsNamedException {
		final var all = new JsonArray();
		final var withoutSecret = new JsonArray();
		final var created = new HashMap<String, String>();
		String secret = null;
		for (var element : JsonUtils.getAsJsonArray(operations)) {
			final var method = JsonUtils.getAsString(element, "method");
			final var params = JsonUtils.getAsJsonObject(element, "params");
			final var isCreate = method.equals("createComponentConfig");
			final var target = isCreate ? "factoryPid" : "componentId";
			final var name = JsonUtils.getAsString(params, target);
			if (name.isBlank()) {
				throw new OpenemsException("A change does not name its component");
			}
			if (method.equals("deleteComponentConfig")) {
				all.add(operation(method, target, name, null));
				withoutSecret.add(operation(method, target, name, null));
				continue;
			}
			if (!isCreate && !method.equals("updateComponentConfig")) {
				throw new OpenemsException("An update can only create, update, or delete components");
			}
			final var type = isCreate ? name : created.getOrDefault(name, types.ofComponent(name));
			final var passwords = type == null ? Optional.<Set<String>>empty() : types.passwordsOf(type);
			final var properties = new JsonArray();
			final var hidden = new JsonArray();
			for (var p : JsonUtils.getAsJsonArray(params, "properties")) {
				final var setting = JsonUtils.getAsString(p, "name");
				final var value = JsonUtils.getSubElement(p, "value");
				if (isMasked(value)) {
					throw new OpenemsException(
							"The setting " + setting + " of " + name + " holds a hidden value instead of the real one");
				}
				if (isCreate && setting.equals("id") && value.isJsonPrimitive()) {
					created.put(value.getAsString(), type);
				}
				final var isSecret = !isEmpty(value) && (ConfigSecrets.holdsSecret(setting, value)
						|| passwords.isPresent() && passwords.get().contains(setting.toLowerCase()));
				// Of an unknown type, only the ID is sure to be no password
				final var isUnknown = passwords.isEmpty() && !setting.equals("id") && !isEmpty(value);
				if (isSecret) {
					secret = "The setting " + setting + " of " + name + " holds a secret";
				} else if (isUnknown && secret == null) {
					secret = "The type of " + name + " is not known, so its settings could hold a secret";
				}
				properties.add(property(setting, value));
				hidden.add(isSecret || isUnknown ? property(setting, null) : property(setting, value));
			}
			all.add(operation(method, target, name, properties));
			withoutSecret.add(operation(method, target, name, hidden));
		}
		if (all.isEmpty()) {
			throw new OpenemsException("The update holds no change");
		}
		if (all.toString().length() > MAX_LENGTH) {
			throw new OpenemsException("The update is too long");
		}
		return new Operations(all, withoutSecret, secret);
	}

	private static JsonObject operation(String method, String target, String name, JsonArray properties) {
		final var params = new JsonObject();
		params.addProperty(target, name);
		if (properties != null) {
			params.add("properties", properties);
		}
		final var result = new JsonObject();
		result.addProperty("method", method);
		result.add("params", params);
		return result;
	}

	/** A property, or one with a hidden value if the value is null. */
	private static JsonObject property(String name, JsonElement value) {
		final var result = new JsonObject();
		result.addProperty("name", name);
		if (value == null) {
			result.addProperty("value", ConfigSecrets.HIDDEN);
		} else {
			result.add("value", value);
		}
		return result;
	}

	private static boolean isEmpty(JsonElement value) {
		return value.isJsonNull() || value.isJsonPrimitive() && value.getAsString().isEmpty()
				|| value.isJsonArray() && value.getAsJsonArray().isEmpty();
	}

	/** Edge checks this too, but the author learns it at once here. */
	private static boolean isMasked(JsonElement value) {
		if (value.isJsonArray()) {
			return value.getAsJsonArray().asList().stream().anyMatch(Operations::isMasked);
		}
		if (value.isJsonObject()) {
			return value.getAsJsonObject().entrySet().stream().map(Map.Entry::getValue).anyMatch(Operations::isMasked);
		}
		return value.isJsonPrimitive() && (value.getAsString().equals(ConfigSecrets.HIDDEN)
				|| value.getAsString().contains("\"" + ConfigSecrets.HIDDEN + "\""));
	}
}
