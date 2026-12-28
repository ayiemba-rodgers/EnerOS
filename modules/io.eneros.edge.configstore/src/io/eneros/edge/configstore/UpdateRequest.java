package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.type.CreateComponentConfig;
import io.openems.common.jsonrpc.type.DeleteComponentConfig;
import io.openems.common.jsonrpc.type.UpdateComponentConfig;
import io.openems.common.utils.JsonUtils;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.user.User;

/**
 * A configuration update with its changes. All of it is checked before the first
 * change is made.
 */
record UpdateRequest(String id, String basedOn, List<JsonObject> operations) {

	/** One change, ready to be applied. */
	interface Step {
		void apply(ComponentManager manager, User user) throws OpenemsNamedException;
	}

	/** What Edge has now. */
	record Existing(Set<String> componentIds, Predicate<String> isFactory) {
	}

	/** OpenEMS shows this text in place of a secret. */
	private static final String MASK = "xxx";

	static String id(JsonObject params) throws OpenemsNamedException {
		final var id = JsonUtils.getAsString(params, "updateId");
		if (!id.matches("[A-Za-z0-9-]{1,64}")) {
			throw new OpenemsException("The update ID is not valid");
		}
		return id;
	}

	static UpdateRequest from(JsonObject params) throws OpenemsNamedException {
		final var id = id(params);
		final var operations = new ArrayList<JsonObject>();
		for (var operation : JsonUtils.getAsJsonArray(params, "operations")) {
			operations.add(JsonUtils.getAsJsonObject(operation));
		}
		return new UpdateRequest(id, JsonUtils.getAsString(params, "basedOn"), operations);
	}

	List<Step> steps(Existing existing) throws OpenemsNamedException {
		if (this.operations.isEmpty()) {
			throw new OpenemsException("The update holds no change");
		}
		final var ids = new HashSet<>(existing.componentIds);
		final var result = new ArrayList<Step>();
		for (var operation : this.operations) {
			final var params = JsonUtils.getAsJsonObject(operation, "params");
			result.add(switch (JsonUtils.getAsString(operation, "method")) {
			case "createComponentConfig" -> {
				final var request = new CreateComponentConfig().getRequestSerializer().deserialize(params);
				final var id = request.getComponentId();
				if (!existing.isFactory.test(request.factoryPid())) {
					throw new OpenemsException("The component type " + request.factoryPid() + " does not exist");
				}
				if (id == null || id.isBlank() || !ids.add(id)) {
					throw new OpenemsException("The component ID " + id + " is missing or already used");
				}
				refuseMask(id, params);
				yield (manager, user) -> manager.handleCreateComponentConfigRequestGuarded(user, request);
			}
			case "updateComponentConfig" -> {
				final var request = new UpdateComponentConfig().getRequestSerializer().deserialize(params);
				require(ids, request.componentId());
				if (request.properties().stream().anyMatch(p -> p.name().equals("id"))) {
					throw new OpenemsException("The ID of a component cannot be changed");
				}
				refuseMask(request.componentId(), params);
				yield (manager, user) -> manager.handleUpdateComponentConfigRequestGuarded(user, request);
			}
			case "deleteComponentConfig" -> {
				final var request = new DeleteComponentConfig().getRequestSerializer().deserialize(params);
				require(ids, request.componentId());
				ids.remove(request.componentId());
				yield (manager, user) -> manager.handleDeleteComponentConfigRequestGuarded(user, request);
			}
			default -> throw new OpenemsException("An update can only create, update, or delete components");
			});
		}
		return result;
	}

	/**
	 * Returns the configuration files as they are after this update. Call
	 * {@link #steps} first, which checks the changes themselves.
	 *
	 * @param files  the configuration files by PID
	 * @param typeOf the type of a component that has no file yet, or null
	 * @return the files
	 * @throws OpenemsNamedException if a change cannot be read
	 */
	Map<String, Dictionary<String, Object>> after(Map<String, Dictionary<String, Object>> files,
			UnaryOperator<String> typeOf) throws OpenemsNamedException {
		final var result = new TreeMap<>(files);
		for (var operation : this.operations) {
			final var params = JsonUtils.getAsJsonObject(operation, "params");
			final var file = new Hashtable<String, Object>();
			final String pid;
			if (JsonUtils.getAsString(operation, "method").equals("createComponentConfig")) {
				final var type = JsonUtils.getAsString(params, "factoryPid");
				file.put("service.factoryPid", type);
				setAll(file, params);
				pid = type + "." + file.get("id");
			} else {
				final var id = JsonUtils.getAsString(params, "componentId");
				final var existing = result.entrySet().stream().filter(f -> Settings.id(f.getKey(), f.getValue()).equals(id))
						.map(Map.Entry::getKey).findFirst().orElse(null);
				if (JsonUtils.getAsString(operation, "method").equals("deleteComponentConfig")) {
					if (existing != null) {
						result.remove(existing);
					}
					continue;
				}
				if (existing != null) {
					final var before = result.get(existing);
					Collections.list(before.keys()).forEach(k -> file.put(k, before.get(k)));
				} else {
					file.put("id", id);
				}
				setAll(file, params);
				final var type = existing == null ? typeOf.apply(id) : null;
				pid = existing != null ? existing : type != null ? type : id;
			}
			result.put(pid, file);
		}
		return result;
	}

	private static void setAll(Hashtable<String, Object> file, JsonObject params) throws OpenemsNamedException {
		for (var property : JsonUtils.getAsJsonArray(params, "properties")) {
			final var name = JsonUtils.getAsString(property, "name");
			file.keySet().removeIf(k -> k.equalsIgnoreCase(name));
			final var value = JsonUtils.getSubElement(property, "value");
			if (value.isJsonArray()) {
				file.put(name, value.getAsJsonArray().asList().stream().map(UpdateRequest::plain).toList());
			} else if (!value.isJsonNull()) {
				file.put(name, plain(value));
			}
		}
	}

	private static Object plain(JsonElement value) {
		if (!value.isJsonPrimitive()) {
			return value.toString();
		}
		final var primitive = value.getAsJsonPrimitive();
		return primitive.isBoolean() ? (Object) primitive.getAsBoolean()
				: primitive.isNumber() ? (Object) primitive.getAsBigDecimal() : primitive.getAsString();
	}

	private static void require(Set<String> ids, String id) throws OpenemsException {
		if (!ids.contains(id)) {
			throw new OpenemsException("The component " + id + " does not exist");
		}
	}

	/** A masked value must never replace the real secret. */
	private static void refuseMask(String id, JsonObject params) throws OpenemsNamedException {
		for (var property : JsonUtils.getAsJsonArray(params, "properties")) {
			if (isMasked(property.getAsJsonObject().get("value"))) {
				throw new OpenemsException("The setting " + JsonUtils.getAsString(property, "name") + " of " + id
						+ " holds a hidden value instead of the real one");
			}
		}
	}

	static boolean isMasked(JsonElement value) {
		if (value == null || value.isJsonNull()) {
			return false;
		}
		if (value.isJsonArray()) {
			return value.getAsJsonArray().asList().stream().anyMatch(UpdateRequest::isMasked);
		}
		if (value.isJsonObject()) {
			return value.getAsJsonObject().asMap().values().stream().anyMatch(UpdateRequest::isMasked);
		}
		final var text = value.getAsString();
		return text.equals(MASK) || text.contains("\"" + MASK + "\""); // the second one: JSON as text
	}
}
