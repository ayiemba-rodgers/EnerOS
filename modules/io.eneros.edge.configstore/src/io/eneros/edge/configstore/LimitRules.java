package io.eneros.edge.configstore;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks the settings of the module io.eneros.edge.limits: every battery and solar
 * inverter that a Controller uses needs hardware limits, and the limits must make
 * sense. See the Detailed Design Document, sections 6.3 and 8.5.
 */
final class LimitRules {

	static final String BATTERY = "EnerOS.Limit.Battery";
	static final String SETPOINT = "EnerOS.Limit.Setpoint";
	static final String SWITCH = "EnerOS.Limit.Switch";
	static final String TRIP = "EnerOS.Limit.Trip";

	private static final String MISSING = "hardware limit";
	private static final String POWER_LIMIT = "/ActivePowerLimit";
	private static final int MAX_DEPTH = 4;

	interface Found {
		void add(String component, String setting, String text, Object value);
	}

	private final Map<String, Map<String, Object>> components = new HashMap<>();
	private final Set<String> batteries = new HashSet<>();
	private final Set<String> inverters = new HashSet<>();
	private final Found found;

	private LimitRules(Found found) {
		this.found = found;
	}

	/**
	 * Finds the faults.
	 *
	 * @param files the configuration files by PID
	 * @param types the component types
	 * @param found takes the faults
	 */
	static void check(Map<String, Dictionary<String, Object>> files, ComponentTypes types, Found found) {
		if (types.get(BATTERY) == null) {
			return; // this Edge does not have the module
		}
		final var rules = new LimitRules(found);
		files.forEach((pid, file) -> {
			final var settings = new HashMap<String, Object>();
			for (var name : Settings.names(pid, file)) {
				settings.put(name.toLowerCase(), file.get(name));
			}
			final var id = Settings.id(pid, file);
			rules.components.put(id, settings);
			if (isEnabled(settings)) {
				rules.checkLimit(id, Snapshot.typeOf(pid, file), settings);
			}
		});
		files.forEach((pid, file) -> {
			final var type = types.get(Snapshot.typeOf(pid, file));
			final var settings = rules.components.get(Settings.id(pid, file));
			if (type != null && type.isController() && isEnabled(settings)) {
				rules.checkAssets(settings, "ess", rules.batteries);
				rules.checkAssets(settings, "pvinverter", rules.inverters);
			}
		});
	}

	private static boolean isEnabled(Map<String, Object> settings) {
		return !"false".equalsIgnoreCase(String.valueOf(settings.get("enabled")));
	}

	// ---- assets ----

	private void checkAssets(Map<String, Object> controller, String kind, Set<String> limited) {
		for (var asset : named(controller, kind)) {
			for (var part : this.partsOf(asset, kind, 0)) {
				if (this.components.containsKey(part) && !limited.contains(part)) {
					this.found.add(part, MISSING, "is missing", null);
				}
			}
		}
	}

	private static List<String> named(Map<String, Object> settings, String kind) {
		final var result = new ArrayList<String>();
		result.addAll(texts(settings.get(kind + ".id")));
		result.addAll(texts(settings.get(kind + ".ids")));
		return result;
	}

	/** A cluster has no limits of its own. Its parts have. */
	private List<String> partsOf(String asset, String kind, int depth) {
		final var parts = texts(this.components.getOrDefault(asset, Map.of()).get(kind + ".ids"));
		if (parts.isEmpty() || depth > MAX_DEPTH) {
			return List.of(asset);
		}
		return parts.stream().flatMap(p -> this.partsOf(p, kind, depth + 1).stream()).toList();
	}

	private static List<String> texts(Object value) {
		return Validation.elements(value).stream().map(Object::toString).filter(t -> !t.isBlank()).toList();
	}

	// ---- limits ----

	private void checkLimit(String id, String type, Map<String, Object> settings) {
		switch (type) {
		case BATTERY -> {
			this.batteries.addAll(texts(settings.get("ess.id")));
			this.require(id, settings, "ess.id");
			for (var name : List.of("maxChargePower", "maxDischargePower")) {
				this.inRange(id, settings, name, 0, Integer.MAX_VALUE);
			}
			final var min = this.inRange(id, settings, "minSoc", 0, 100);
			final var max = this.inRange(id, settings, "maxSoc", 0, 100);
			if (min != null && max != null && min.compareTo(max) >= 0) {
				this.found.add(id, "maxSoc", "is not above minSoc", min + " " + max);
			}
		}
		case SETPOINT -> {
			texts(settings.get("channel")).stream().filter(c -> c.endsWith(POWER_LIMIT))
					.forEach(c -> this.inverters.add(c.substring(0, c.length() - POWER_LIMIT.length())));
			this.require(id, settings, "channel");
			final var lower = this.inRange(id, settings, "lowerLimit", Integer.MIN_VALUE, Integer.MAX_VALUE);
			final var upper = this.inRange(id, settings, "upperLimit", Integer.MIN_VALUE, Integer.MAX_VALUE);
			if (lower != null && upper != null && lower.compareTo(upper) > 0) {
				this.found.add(id, "upperLimit", "is below lowerLimit", lower + " " + upper);
			}
		}
		case SWITCH -> {
			this.require(id, settings, "channel");
			this.inRange(id, settings, "secondsBetweenChanges", 1, Integer.MAX_VALUE);
		}
		case TRIP -> this.require(id, settings, "tripChannels");
		default -> {
		}
		}
	}

	private void require(String id, Map<String, Object> settings, String name) {
		if (texts(settings.get(name.toLowerCase())).isEmpty()) {
			this.found.add(id, name, "is missing", null);
		}
	}

	/** Returns null if the value is missing or no number. The type check names a wrong type. */
	private BigDecimal inRange(String id, Map<String, Object> settings, String name, int min, int max) {
		final var value = settings.get(name.toLowerCase());
		if (value == null || value.toString().isBlank()) {
			this.found.add(id, name, "is missing", null);
			return null;
		}
		final var number = Validation.number(value);
		if (number == null) {
			return null;
		}
		if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
			this.found.add(id, name, "is not in the allowed range", value);
			return null;
		}
		return number;
	}
}
