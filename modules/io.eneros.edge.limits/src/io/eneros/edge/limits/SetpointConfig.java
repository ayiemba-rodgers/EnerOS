package io.eneros.edge.limits;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Limit Setpoint", //
		description = "Keeps the values that are written to a Channel within a range. The power limit of a solar inverter is written in every control cycle.")
@interface SetpointConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "limitSetpoint0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this limit enabled? A limit that is not enabled is not kept.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Channel", description = "Address of the Channel, for example pvInverter0/ActivePowerLimit.")
	String channel();

	@AttributeDefinition(name = "Lower limit", description = "Lowest value that may be written, in the unit of the Channel.")
	int lowerLimit();

	@AttributeDefinition(name = "Upper limit", description = "Highest value that may be written, in the unit of the Channel.")
	int upperLimit();

	String webconsole_configurationFactory_nameHint() default "EnerOS Limit Setpoint [{id}]";
}
