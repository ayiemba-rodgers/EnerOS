package io.eneros.edge.configstore;

import java.util.Dictionary;
import java.util.Map;

import com.google.gson.JsonNull;

import io.eneros.edge.configstore.LimitRules.Found;

/**
 * Checks the settings of the site and of the operating mode Controllers: a site
 * with a grid connection needs a utility grid meter that is no generator meter. See
 * the Detailed Design Document, section 6.3.
 */
final class SiteRules {

	static final String SITE = "EnerOS.Site";
	static final String SELF_CONSUMPTION = "EnerOS.Controller.SelfConsumption";

	private static final String SITE_ID = "_enerosSite";
	private static final String GENERATOR_METER = "GRID_GENSET";

	private final Map<String, Dictionary<String, Object>> files;
	private final ComponentTypes types;
	private final Found found;

	private SiteRules(Map<String, Dictionary<String, Object>> files, ComponentTypes types, Found found) {
		this.files = files;
		this.types = types;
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
		if (types.get(SITE) == null) {
			return; // this Edge does not have the module
		}
		final var rules = new SiteRules(files, types, found);
		rules.checkGrid();
		files.forEach((pid, file) -> {
			if (Snapshot.typeOf(pid, file).equals(SELF_CONSUMPTION)) {
				final var id = Settings.id(pid, file);
				rules.checkPercent(id, file, "reserveSoc");
				rules.checkPercent(id, file, "reserveDistance");
			}
		});
	}

	private void checkGrid() {
		final var site = this.files.get(SITE);
		final var id = site == null ? SITE_ID : Settings.id(SITE, site);
		final var connection = site == null ? "" : this.valueOf(SITE, site, "gridConnection");
		if (connection.isEmpty() || connection.equals("NOT_SET")) {
			this.found.add(id, "gridConnection", "is not set", null);
			return;
		}
		if (number(this.valueOf(SITE, site, "minGridVoltage")) < 0) {
			this.found.add(id, "minGridVoltage", "is not in the allowed range",
					this.valueOf(SITE, site, "minGridVoltage"));
		}
		if (!connection.equals("YES")) {
			return;
		}
		final var meter = this.valueOf(SITE, site, "gridMeter.id");
		if (meter.isBlank()) {
			this.found.add(id, "gridMeter.id", "is missing", null);
			return;
		}
		// A meter that does not exist is found by the check of all references
		this.files.forEach((pid, file) -> {
			if (Settings.id(pid, file).equals(meter)
					&& this.valueOf(Snapshot.typeOf(pid, file), file, "type").equals(GENERATOR_METER)) {
				this.found.add(id, "gridMeter.id", "names a generator meter", meter);
			}
		});
	}

	private void checkPercent(String id, Dictionary<String, Object> file, String name) {
		final var value = this.valueOf(SELF_CONSUMPTION, file, name);
		final var number = number(value);
		if (number < 0 || number > 100) {
			this.found.add(id, name, "is not in the allowed range", value);
		}
	}

	/** Returns 0 for a text that is no number. The type check names it. */
	private static double number(String value) {
		final var number = Validation.number(value);
		return number == null ? 0 : number.doubleValue();
	}

	/** Returns the value, or the default of its type, or an empty text. */
	private String valueOf(String type, Dictionary<String, Object> file, String name) {
		for (var n : Settings.names(type, file)) {
			if (n.equalsIgnoreCase(name)) {
				return String.valueOf(file.get(n));
			}
		}
		final var known = this.types.get(type);
		final var setting = known == null ? null : known.settings().get(name.toLowerCase());
		return setting == null || setting.defaultValue() instanceof JsonNull || !setting.defaultValue().isJsonPrimitive()
				? ""
				: setting.defaultValue().getAsString();
	}
}
