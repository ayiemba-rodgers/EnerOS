package io.eneros.edge.limits;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Limit Switch", //
		description = "Keeps a minimum time between two changes of an on/off Channel, for example of a relay.")
@interface SwitchConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "limitSwitch0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this limit enabled? A limit that is not enabled is not kept.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Channel", description = "Address of the Channel, for example io0/Relay1.")
	String channel();

	@AttributeDefinition(name = "Seconds between changes", description = "Minimum time between two changes. It also applies after a start.")
	int secondsBetweenChanges();

	String webconsole_configurationFactory_nameHint() default "EnerOS Limit Switch [{id}]";
}
