package io.eneros.edge.configstore.api;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules for the settings of backup coordination. The configuration store checks
 * a change with them, and the Controller does not run with settings that break them.
 * See the Detailed Design Document, sections 6.3 and 7.4.
 *
 * @param generatorMeter    the ID of the generator meter, or empty without a generator
 * @param startChannel      the address of the start relay, or empty if EnerOS does not
 *                          start the generator
 * @param isStartedBySoc    true if the state of charge starts and stops the generator
 * @param startSoc          the state of charge at which it starts, in %
 * @param stopSoc           the state of charge at which it stops, in %
 * @param minGeneratorPower the lowest power of the generator in W
 * @param maxGeneratorPower the highest power of the generator in W
 */
public record BackupRules(String generatorMeter, String startChannel, boolean isStartedBySoc, double startSoc,
		double stopSoc, double minGeneratorPower, double maxGeneratorPower) {

	/**
	 * What is wrong. The text never holds a value of the settings.
	 *
	 * @param setting the name of the setting
	 * @param text    what is wrong with it
	 */
	public record Fault(String setting, String text) {
	}

	/**
	 * Finds the settings that are missing or contradict each other.
	 *
	 * @return the faults, or an empty list
	 */
	public List<Fault> faults() {
		final var faults = new ArrayList<Fault>();
		if (this.generatorMeter.isBlank()) {
			if (!this.startChannel.isBlank()) {
				faults.add(new Fault("generatorMeter.id", "is missing"));
			}
			return faults;
		}
		if (this.minGeneratorPower < 0) {
			faults.add(new Fault("minGeneratorPower", "is not set"));
		}
		if (this.maxGeneratorPower <= Math.max(0, this.minGeneratorPower)) {
			faults.add(new Fault("maxGeneratorPower", "is not above minGeneratorPower"));
		}
		if (!this.startChannel.isBlank() && this.isStartedBySoc) {
			if (this.startSoc < 0 || this.startSoc > 100) {
				faults.add(new Fault("startSoc", "is not in the allowed range"));
			}
			if (this.stopSoc <= this.startSoc || this.stopSoc > 100) {
				faults.add(new Fault("stopSoc", "is not above startSoc, or above 100"));
			}
		}
		return faults;
	}
}
