package io.eneros.edge.limits;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Limit Battery", //
		description = "Keeps the power and the state of charge of a battery within its hardware limits.")
@interface BatteryConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "limitBattery0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this limit enabled? A limit that is not enabled is not kept.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Ess-ID", description = "ID of the battery.")
	String ess_id();

	@AttributeDefinition(name = "Max charge power [W]", description = "Highest charge power, as a positive number.")
	int maxChargePower();

	@AttributeDefinition(name = "Max discharge power [W]", description = "Highest discharge power, as a positive number.")
	int maxDischargePower();

	@AttributeDefinition(name = "Min state of charge [%]", description = "At this state of charge and below, the battery is not discharged.")
	int minSoc();

	@AttributeDefinition(name = "Max state of charge [%]", description = "At this state of charge and above, the battery is not charged.")
	int maxSoc();

	String webconsole_configurationFactory_nameHint() default "EnerOS Limit Battery [{id}]";
}
