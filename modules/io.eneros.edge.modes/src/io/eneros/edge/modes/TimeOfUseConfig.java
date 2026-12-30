package io.eneros.edge.modes;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import io.eneros.edge.control.api.Mode;

@ObjectClassDefinition(//
		name = "EnerOS Controller Time-of-Use", //
		description = "Charges a battery or keeps its energy during the periods of a schedule, in the timezone of the site.")
@interface TimeOfUseConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "ctrlTimeOfUse0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this Component enabled? Use the mode to switch the Controller off.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Mode", description = "Automatic, manual with a fixed power, or off")
	Mode mode() default Mode.OFF;

	@AttributeDefinition(name = "Ess-ID", description = "ID of the battery.")
	String ess_id();

	@AttributeDefinition(name = "Periods", description = "For example 'MON-FRI 22:00-06:00 CHARGE 3000 W 80 %' or 'MON-SUN 18:00-22:00 HOLD'. The days are those on which the period starts. Periods must not overlap.")
	String[] periods() default {};

	@AttributeDefinition(name = "Distance to the target [%]", description = "After the target is reached, the battery is charged again when its state of charge is this far below it.")
	int targetDistance() default 3;

	@AttributeDefinition(name = "Largest clock error [s]", description = "The schedule runs while the estimated error of the clock is not larger. From 1 to 3600.")
	int maxClockError() default 60;

	@AttributeDefinition(name = "Manual power [W]", description = "The power of the battery in manual mode. Positive discharges, negative charges.")
	int manualPower() default 0;

	String webconsole_configurationFactory_nameHint() default "EnerOS Controller Time-of-Use [{id}]";
}
