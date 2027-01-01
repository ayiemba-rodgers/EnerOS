package io.eneros.edge.configstore;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import io.openems.common.types.EdgeConfig;
import io.openems.common.types.OpenemsType;

/** What this Edge knows about the types of its components. */
interface ComponentTypes {

	/**
	 * What matters here about one type.
	 *
	 * @param passwords    the settings that are marked as a password, in lower case
	 * @param canBeOff     true if a component of this type can be switched off
	 * @param natures      what a component of this type is, for example a Controller
	 * @param settings     the settings by name, in lower case
	 */
	record Type(Set<String> passwords, boolean canBeOff, Set<String> natures, Map<String, Setting> settings) {

		static final String CONTROLLER = "io.openems.edge.controller.api.Controller";

		/** Returns true if the Scheduler can run a component of this type. */
		boolean isController() {
			return this.natures.contains(CONTROLLER);
		}
	}

	/**
	 * One setting of a type.
	 *
	 * @param name         the name as OpenEMS writes it
	 * @param type         the type of its value, or of each value of a list
	 * @param isList       true if it can hold several values
	 * @param options      the only allowed values, or empty if there is no such list
	 * @param defaultValue the default, or {@link JsonNull} if there is none
	 */
	record Setting(String name, OpenemsType type, boolean isList, Set<String> options, JsonElement defaultValue) {

		private static Setting of(EdgeConfig.Factory.Property property) {
			final var options = new HashSet<String>();
			var schema = property.toJson().get("schema") instanceof JsonObject o ? o : null;
			if (schema != null && schema.get("fieldArray") instanceof JsonObject field) {
				schema = field;
			}
			if (schema != null && schema.get("templateOptions") instanceof JsonObject input
					&& input.get("options") instanceof JsonArray list) {
				list.forEach(option -> options.add(option.getAsJsonObject().get("value").getAsString()));
			}
			final var defaultValue = property.getDefaultValue();
			return new Setting(property.getId(), property.getType(),
					// OpenEMS marks each single value as required, except the alias
					!property.isRequired() && !property.getId().equals("alias"), options,
					defaultValue == null ? JsonNull.INSTANCE : defaultValue);
		}
	}

	/** Returns null if the type is not known. */
	Type get(String name);

	static ComponentTypes of(Map<String, EdgeConfig.Factory> factories) {
		return name -> {
			final var factory = factories.get(name);
			if (factory == null) {
				return null;
			}
			final var passwords = new HashSet<String>();
			final var settings = new HashMap<String, Setting>();
			for (var property : factory.getProperties()) {
				final var id = property.getId().toLowerCase();
				if (property.isPassword()) {
					passwords.add(id);
				}
				settings.put(id, Setting.of(property));
			}
			return new Type(passwords, settings.containsKey("enabled"),
					Set.copyOf(Arrays.asList(factory.getNatureIds())), settings);
		};
	}
}
