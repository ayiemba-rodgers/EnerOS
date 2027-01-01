package io.eneros.edge.configstore;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.OpenemsType;

/**
 * Finds faults in a configuration. See the Detailed Design Document, section
 * 6.3. OpenEMS itself accepts all of them.
 */
final class Validation {

	/**
	 * One fault. The text never holds the value, because it can be a secret.
	 *
	 * @param component the Component-ID
	 * @param setting   the name of the setting
	 * @param text      what is wrong
	 * @param value     the fingerprint of the value. A fault that gets another wrong
	 *                  value is a new one
	 */
	record Fault(String component, String setting, String text, String value) {

		@Override
		public String toString() {
			return this.setting + " of " + this.component + " " + this.text;
		}

		private JsonObject toJson() {
			final var result = new JsonObject();
			result.addProperty("component", this.component);
			result.addProperty("setting", this.setting);
			result.addProperty("fault", this.text);
			return result;
		}
	}

	/** What only the running Edge can tell. */
	interface Site {

		/** Returns the timezone of the operating system, or null to leave out this check. */
		ZoneId timezone();

		/** Returns true for a component that runs without a configuration file, such as _sum. */
		boolean isBuiltIn(String componentId);

		/** Returns the Channel-IDs, or null if no component with this ID and type runs. */
		Set<String> channelsOf(String componentId, String type);

		/** Returns the Channels of {@link #channelsOf} that can be written. */
		Set<String> writableChannelsOf(String componentId, String type);
	}

	static final String META = "Core.Meta";
	static final String TIMEZONE = "timezone";

	private static final int MAX_NAMED = 20;
	/** These hold Component-IDs too, although their names end differently. */
	private static final Set<String> REFERENCES = Set.of("meterids", "dcchargerids", "mqttbridgeid");
	private static final Pattern CHANNEL_ADDRESS = Pattern.compile("([A-Za-z0-9_-]+)/([A-Za-z0-9_]+)");

	private final Map<String, Dictionary<String, Object>> files;
	private final ComponentTypes types;
	private final Site site;
	/** Components whose running Channels do not belong to these files. */
	private final Set<String> changed;
	private final Map<String, String> typeOfId = new HashMap<>();
	private final Set<Fault> faults = new LinkedHashSet<>();

	private Validation(Map<String, Dictionary<String, Object>> files, ComponentTypes types, Site site,
			Set<String> changed) {
		this.files = files;
		this.types = types;
		this.site = site;
		this.changed = changed;
	}

	/**
	 * Finds the faults in the active configuration.
	 *
	 * @param files the configuration files by PID
	 * @param types the component types
	 * @param site  the {@link Site}
	 * @return the faults
	 */
	static Set<Fault> of(Map<String, Dictionary<String, Object>> files, ComponentTypes types, Site site) {
		return new Validation(files, types, site, Set.of()).find();
	}

	/**
	 * Refuses a change that adds a fault. Faults that are there already do not count,
	 * so that a site can be repaired step by step.
	 *
	 * @param before the configuration files by PID
	 * @param after  the files after the change
	 * @param types  the component types
	 * @param site   the {@link Site}
	 * @throws OpenemsException if so. The message names the settings
	 */
	static void refuseNew(Map<String, Dictionary<String, Object>> before, Map<String, Dictionary<String, Object>> after,
			ComponentTypes types, Site site) throws OpenemsException {
		final var changed = new HashSet<String>();
		after.forEach((pid, file) -> {
			final var old = before.get(pid);
			if (old == null || !Settings.of(pid, old).equals(Settings.of(pid, file))) {
				changed.add(Settings.id(pid, file));
			}
		});
		final var added = new Validation(after, types, site, changed).find();
		added.removeAll(of(before, types, site));
		if (!added.isEmpty()) {
			final var named = added.stream().limit(MAX_NAMED).map(Fault::toString).toList();
			throw new OpenemsException("The configuration is not valid: " + String.join("; ", named)
					+ (added.size() > MAX_NAMED ? "; and " + (added.size() - MAX_NAMED) + " more" : ""));
		}
	}

	static JsonArray toJson(Collection<Fault> faults) {
		final var result = new JsonArray();
		faults.forEach(f -> result.add(f.toJson()));
		return result;
	}

	private Set<Fault> find() {
		this.files.forEach((pid, file) -> {
			final var id = Settings.id(pid, file);
			if (this.typeOfId.putIfAbsent(id, Snapshot.typeOf(pid, file)) != null) {
				this.add(id, "id", "is used twice", pid);
			}
		});
		this.files.forEach((pid, file) -> {
			final var id = Settings.id(pid, file);
			final var typeName = Snapshot.typeOf(pid, file);
			final var type = this.types.get(typeName);
			if (type == null) {
				if (file.get("service.factoryPid") != null) {
					this.add(id, "(type)", "does not exist on this Edge", typeName);
				}
				return;
			}
			final var present = new HashSet<String>();
			for (var name : Settings.names(pid, file)) {
				present.add(name.toLowerCase());
				final var setting = type.settings().get(name.toLowerCase());
				if (setting != null) {
					this.check(id, type, setting, file.get(name));
				}
			}
			type.settings().forEach((name, setting) -> {
				if (type.isController() && !present.contains(name) && isReference(name) && !setting.isList()
						&& setting.defaultValue() instanceof JsonNull) {
					this.add(id, setting.name(), "is missing", null);
				}
			});
		});
		this.checkTimezone();
		LimitRules.check(this.files, this.types, this::add);
		SiteRules.check(this.files, this.types, this::add);
		ControlRules.check(this.files, this.types, this::add);
		return this.faults;
	}

	private void add(String component, String setting, String text, Object value) {
		this.faults.add(new Fault(component, setting, text, Settings.fingerprint(String.valueOf(value))));
	}

	private static boolean isReference(String name) {
		return name.endsWith(".id") || name.endsWith(".ids") || REFERENCES.contains(name);
	}

	private void check(String id, ComponentTypes.Type type, ComponentTypes.Setting setting, Object value) {
		final var values = elements(value);
		if (setting.isList()) {
			values.removeIf(v -> v.toString().isEmpty()); // OpenEMS writes an empty list like this
		}
		final var name = setting.name();
		if (values.size() > 1 && !setting.isList()) {
			this.add(id, name, "holds more than one value", values);
			return;
		}
		for (var v : values) {
			final var fault = typeFault(setting.type(), v);
			if (fault != null) {
				this.add(id, name, fault, v);
			} else if (!setting.options().isEmpty() && !setting.options().contains(v.toString())) {
				this.add(id, name, "is not one of the allowed values", v);
			} else if (isReference(name.toLowerCase())) {
				this.checkReference(id, type, setting, v.toString());
			} else if (name.toLowerCase().contains("channel")) {
				this.checkChannel(id, type, name, v.toString());
			}
		}
	}

	/** Returns what is wrong, or null. OpenEMS can read a number or a boolean from a text. */
	private static String typeFault(OpenemsType type, Object value) {
		return switch (type) {
		case BOOLEAN -> value instanceof Boolean || value.toString().equalsIgnoreCase("true")
				|| value.toString().equalsIgnoreCase("false") ? null : "is not true or false";
		case SHORT -> isWhole(value, Short.MIN_VALUE, Short.MAX_VALUE) ? null : "is not a whole number in the range";
		case INTEGER ->
			isWhole(value, Integer.MIN_VALUE, Integer.MAX_VALUE) ? null : "is not a whole number in the range";
		case LONG -> isWhole(value, Long.MIN_VALUE, Long.MAX_VALUE) ? null : "is not a whole number in the range";
		case FLOAT, DOUBLE -> number(value) != null ? null : "is not a number";
		case STRING -> null;
		};
	}

	private static boolean isWhole(Object value, long min, long max) {
		final var number = number(value);
		if (number == null || value instanceof String && !value.toString().matches("[+-]?[0-9]+")) {
			return false;
		}
		return number.stripTrailingZeros().scale() <= 0 && number.compareTo(BigDecimal.valueOf(min)) >= 0
				&& number.compareTo(BigDecimal.valueOf(max)) <= 0;
	}

	static BigDecimal number(Object value) {
		try {
			return value instanceof Boolean || value.toString().length() > 100 ? null : new BigDecimal(value.toString());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void checkReference(String id, ComponentTypes.Type type, ComponentTypes.Setting setting, String reference) {
		if (reference.isEmpty()) {
			// Outside Controllers, some are optional. An empty default shows this too
			if (type.isController() && !(setting.defaultValue().isJsonPrimitive()
					&& setting.defaultValue().getAsString().isEmpty())) {
				this.add(id, setting.name(), "is empty", reference);
			}
		} else if (!this.exists(reference)) {
			this.add(id, setting.name(), "names a component that does not exist", reference);
		}
	}

	private boolean exists(String componentId) {
		return this.typeOfId.containsKey(componentId) || this.site.isBuiltIn(componentId);
	}

	private void checkChannel(String id, ComponentTypes.Type type, String name, String address) {
		final var match = CHANNEL_ADDRESS.matcher(address);
		if (!match.matches()) {
			return; // not an address, or not used
		}
		final var component = match.group(1);
		if (!this.exists(component)) {
			this.add(id, name, "names a component that does not exist", address);
			return;
		}
		final var typeName = this.typeOfId.get(component);
		final var channels = this.changed.contains(component) ? null : this.site.channelsOf(component, typeName);
		if (channels == null) {
			return;
		}
		if (!channels.contains(match.group(2))) {
			this.add(id, name, "names a Channel that does not exist", address);
		} else if (type.isController() && ControlRules.isWritten(name)
				&& !this.site.writableChannelsOf(component, typeName).contains(match.group(2))) {
			this.add(id, name, "names a Channel that cannot be written", address);
		}
	}

	private void checkTimezone() {
		final var system = this.site.timezone();
		if (system == null) {
			return;
		}
		final var meta = this.files.entrySet().stream()
				.filter(f -> Snapshot.typeOf(f.getKey(), f.getValue()).equals(META)).findFirst().orElse(null);
		final var id = meta == null ? "_meta" : Settings.id(meta.getKey(), meta.getValue());
		final var name = meta == null ? "" : Objects.toString(meta.getValue().get(TIMEZONE), "");
		if (name.isEmpty()) {
			this.add(id, TIMEZONE, "is missing", null);
		} else if (!name.contains("/") || !ZoneId.getAvailableZoneIds().contains(name)) {
			this.add(id, TIMEZONE, "is not a named timezone, such as Africa/Nairobi", name);
		} else if (!ZoneId.of(name).getRules().equals(system.getRules())) {
			this.add(id, TIMEZONE, "does not match the timezone of the Edge operating system", name);
		}
	}

	static List<Object> elements(Object value) {
		if (value instanceof Collection<?> c) {
			return new ArrayList<>(c);
		}
		if (value == null || !value.getClass().isArray()) {
			return value == null ? List.of() : new ArrayList<>(List.of(value));
		}
		final var result = new ArrayList<Object>();
		for (var i = 0; i < Array.getLength(value); i++) {
			result.add(Array.get(value, i));
		}
		return result;
	}
}
