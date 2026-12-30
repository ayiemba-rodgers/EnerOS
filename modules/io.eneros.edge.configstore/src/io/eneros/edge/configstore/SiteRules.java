package io.eneros.edge.configstore;

import java.util.Dictionary;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonNull;

import io.eneros.edge.configstore.LimitRules.Found;
import io.eneros.edge.configstore.api.BackupRules;
import io.eneros.edge.configstore.api.Schedule;

/**
 * Checks the settings of the site and of the operating mode Controllers: a site
 * with a grid connection needs a utility grid meter that is no generator meter. See
 * the Detailed Design Document, section 6.3.
 */
final class SiteRules {

	static final String SITE = "EnerOS.Site";
	static final String SELF_CONSUMPTION = "EnerOS.Controller.SelfConsumption";
	static final String GRID_LIMIT = "EnerOS.Controller.GridLimit";
	static final String TIME_OF_USE = "EnerOS.Controller.TimeOfUse";
	static final String BACKUP = "EnerOS.Controller.Backup";

	private static final String SITE_ID = "_enerosSite";
	private static final String GENERATOR_METER = "GRID_GENSET";
	/** A grid limit that is left out. */
	private static final int NO_LIMIT = -1;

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
			final var id = Settings.id(pid, file);
			switch (Snapshot.typeOf(pid, file)) {
			case SELF_CONSUMPTION -> {
				rules.checkRange(SELF_CONSUMPTION, id, file, "reserveSoc", 0, 100);
				rules.checkRange(SELF_CONSUMPTION, id, file, "reserveDistance", 0, 100);
			}
			case GRID_LIMIT -> rules.checkGridLimit(id, file);
			case TIME_OF_USE -> rules.checkSchedule(id, file);
			case BACKUP -> rules.checkBackup(id, file);
			default -> {
			}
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
		final var generator = this.valueOf(SITE, site, "generatorMeter.id");
		// A meter that does not exist is found by the check of all references
		this.files.forEach((pid, file) -> {
			final var isGenerator = this.valueOf(Snapshot.typeOf(pid, file), file, "type").equals(GENERATOR_METER);
			if (Settings.id(pid, file).equals(meter) && isGenerator) {
				this.found.add(id, "gridMeter.id", "names a generator meter", meter);
			}
			if (Settings.id(pid, file).equals(generator) && !isGenerator) {
				this.found.add(id, "generatorMeter.id", "names no generator meter", generator);
			}
		});
	}

	private void checkGridLimit(String id, Dictionary<String, Object> file) {
		var isSet = false;
		for (var name : List.of("importLimit", "exportLimit")) {
			final var value = this.valueOf(GRID_LIMIT, file, name);
			if (number(value) < NO_LIMIT) {
				this.found.add(id, name, "is not in the allowed range", value);
			}
			isSet |= number(value) != NO_LIMIT;
		}
		if (!isSet) {
			this.found.add(id, "importLimit", "is not set, and exportLimit is not set either", null);
		}
		final var delay = this.valueOf(GRID_LIMIT, file, "warningDelay");
		if (number(delay) < 0) {
			this.found.add(id, "warningDelay", "is not in the allowed range", delay);
		}
		final var min = this.valueOf(GRID_LIMIT, file, "manualMinPower");
		if (number(min) > number(this.valueOf(GRID_LIMIT, file, "manualMaxPower"))) {
			this.found.add(id, "manualMinPower", "is above manualMaxPower", min);
		}
	}

	private void checkSchedule(String id, Dictionary<String, Object> file) {
		final var periods = Settings.names(TIME_OF_USE, file).stream().filter("periods"::equalsIgnoreCase).findFirst()
				.map(n -> Validation.elements(file.get(n))).orElse(List.of()).stream().map(String::valueOf).toList();
		try {
			Schedule.read(periods);
		} catch (Schedule.NotValidException e) {
			this.found.add(id, "periods", e.getMessage(), periods);
		}
		this.checkRange(TIME_OF_USE, id, file, "targetDistance", 0, 100);
		this.checkRange(TIME_OF_USE, id, file, "maxClockError", 1, 3600);
	}

	private void checkBackup(String id, Dictionary<String, Object> file) {
		new BackupRules(this.valueOf(BACKUP, file, "generatorMeter.id"), this.valueOf(BACKUP, file, "startChannel"),
				!this.valueOf(BACKUP, file, "startCondition").equals("OUTAGE"),
				number(this.valueOf(BACKUP, file, "startSoc")), number(this.valueOf(BACKUP, file, "stopSoc")),
				number(this.valueOf(BACKUP, file, "minGeneratorPower")),
				number(this.valueOf(BACKUP, file, "maxGeneratorPower"))).faults()
				.forEach(f -> this.found.add(id, f.setting(), f.text(), this.valueOf(BACKUP, file, f.setting())));
		this.checkRange(BACKUP, id, file, "reserveSoc", 0, 100);
		this.checkRange(BACKUP, id, file, "reserveDistance", 0, 100);
		this.checkRange(BACKUP, id, file, "chargePower", 0, Integer.MAX_VALUE);
		for (var name : List.of("outageDelay", "returnDelay", "minGeneratorVoltage", "startTimeout", "startAttempts",
				"startPause")) {
			this.checkRange(BACKUP, id, file, name, 1, Integer.MAX_VALUE);
		}
		final var min = this.valueOf(BACKUP, file, "manualMinPower");
		if (number(min) > number(this.valueOf(BACKUP, file, "manualMaxPower"))) {
			this.found.add(id, "manualMinPower", "is above manualMaxPower", min);
		}
	}

	private void checkRange(String type, String id, Dictionary<String, Object> file, String name, int min, int max) {
		final var value = this.valueOf(type, file, name);
		final var number = number(value);
		if (number < min || number > max) {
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
