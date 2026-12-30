package io.eneros.edge.modes;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import io.eneros.edge.control.api.Mode;

@ObjectClassDefinition(//
		name = "EnerOS Controller Backup", //
		description = "Coordinates a battery, a solar inverter and a backup generator while the utility grid is absent.")
@interface BackupConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "ctrlBackup0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this Component enabled? Use the mode to switch the Controller off.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Mode", description = "Automatic, manual with fixed values, or off. Off does not stop a generator that runs.")
	Mode mode() default Mode.OFF;

	@AttributeDefinition(name = "Ess-ID", description = "ID of the battery.")
	String ess_id();

	@AttributeDefinition(name = "Outage delay [s]", description = "An outage counts after this time.")
	int outageDelay() default 5;

	@AttributeDefinition(name = "Return delay [s]", description = "The outage ends when the utility grid has been back for this time.")
	int returnDelay() default 60;

	@AttributeDefinition(name = "Backup reserve [%]", description = "While the utility grid is there, the battery is not discharged at this state of charge and below. 0 is no reserve.")
	int reserveSoc() default 0;

	@AttributeDefinition(name = "Distance to the reserve [%]", description = "After the reserve is reached, the battery may be discharged again when its state of charge is this far above it.")
	int reserveDistance() default 3;

	@AttributeDefinition(name = "Generator meter", description = "ID of the meter that measures the generator. Empty without a generator.")
	String generatorMeter_id() default "";

	@AttributeDefinition(name = "Min generator voltage [V]", description = "The generator counts as running from this voltage between phase and neutral.")
	int minGeneratorVoltage() default 180;

	@AttributeDefinition(name = "Lowest generator power [W]", description = "The battery and solar keep the generator above it. Must be set with a generator.")
	int minGeneratorPower() default -1;

	@AttributeDefinition(name = "Highest generator power [W]", description = "The battery keeps the generator below it. Must be set with a generator.")
	int maxGeneratorPower() default -1;

	@AttributeDefinition(name = "Charge power on the generator [W]", description = "While the generator runs, the battery charges with at least this power, within the highest generator power. 0 charges only for the lowest generator power.")
	int chargePower() default 0;

	@AttributeDefinition(name = "Start Channel", description = "Address of the relay that starts the generator, for example io0/Relay1. Empty if the transfer switch starts it.")
	String startChannel() default "";

	@AttributeDefinition(name = "Start condition", description = "By the state of charge, or at every outage for a battery that cannot supply the load alone.")
	StartCondition startCondition() default StartCondition.STATE_OF_CHARGE;

	@AttributeDefinition(name = "Start at [%]", description = "The generator starts at this state of charge and below.")
	int startSoc() default -1;

	@AttributeDefinition(name = "Stop at [%]", description = "The generator stops at this state of charge and above.")
	int stopSoc() default -1;

	@AttributeDefinition(name = "Start timeout [s]", description = "A start has failed when the generator does not run after this time.")
	int startTimeout() default 60;

	@AttributeDefinition(name = "Start attempts", description = "After this many failed starts, the generator is not started again.")
	int startAttempts() default 3;

	@AttributeDefinition(name = "Pause between starts [s]", description = "Time after a failed start until the next one.")
	int startPause() default 30;

	@AttributeDefinition(name = "Solar inverter", description = "ID of the solar inverter or its cluster that is limited when the battery cannot take the excess. Empty without one.")
	String pvInverter_id() default "";

	@AttributeDefinition(name = "Manual lowest power [W]", description = "The lowest power of the battery in manual mode. Negative charges.")
	int manualMinPower() default 0;

	@AttributeDefinition(name = "Manual highest power [W]", description = "The highest power of the battery in manual mode. Positive discharges.")
	int manualMaxPower() default 0;

	@AttributeDefinition(name = "Manual generator start", description = "Runs the generator in manual mode, if there is a start Channel.")
	boolean manualStart() default false;

	String webconsole_configurationFactory_nameHint() default "EnerOS Controller Backup [{id}]";
}
