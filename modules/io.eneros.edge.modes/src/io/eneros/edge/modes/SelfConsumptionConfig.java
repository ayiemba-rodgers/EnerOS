package io.eneros.edge.modes;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import io.eneros.edge.control.api.Mode;

@ObjectClassDefinition(//
		name = "EnerOS Controller Self-Consumption", //
		description = "Charges a battery from excess solar and discharges it for the load of the site.")
@interface SelfConsumptionConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "ctrlSelfConsumption0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this Component enabled? Use the mode to switch the Controller off.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Mode", description = "Automatic, manual with a fixed power, or off")
	Mode mode() default Mode.OFF;

	@AttributeDefinition(name = "Ess-ID", description = "ID of the battery.")
	String ess_id();

	@AttributeDefinition(name = "Target grid power [W]", description = "The power at the utility grid meter that the Controller aims for. Positive is import, negative is export.")
	int targetGridPower() default 0;

	@AttributeDefinition(name = "Reserve [%]", description = "At this state of charge and below, this Controller does not discharge the battery. It must be set.")
	int reserveSoc() default SelfConsumption.NOT_SET;

	@AttributeDefinition(name = "Distance to the reserve [%]", description = "The battery is discharged again when its state of charge is this far above the reserve.")
	int reserveDistance() default 3;

	@AttributeDefinition(name = "Manual power [W]", description = "The power of the battery in manual mode. Positive discharges, negative charges.")
	int manualPower() default 0;

	String webconsole_configurationFactory_nameHint() default "EnerOS Controller Self-Consumption [{id}]";
}
