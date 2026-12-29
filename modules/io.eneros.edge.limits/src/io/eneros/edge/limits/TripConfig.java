package io.eneros.edge.limits;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Limit Trip", //
		description = "Stops an asset after a trip until it is reset on the device and released.")
@interface TripConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "limitTrip0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this limit enabled? A limit that is not enabled is not kept.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Trip Channels", description = "Addresses of the Channels that are true during a trip, for example batteryInverter0/FaultStatus.")
	String[] tripChannels();

	@AttributeDefinition(name = "Blocked Channels", description = "Addresses of the Channels that are not written after a trip, such as start and reset commands.")
	String[] blockedChannels() default {};

	@AttributeDefinition(name = "Ess-IDs", description = "IDs of the batteries that are held at 0 W after a trip.")
	String[] ess_ids() default {};

	String webconsole_configurationFactory_nameHint() default "EnerOS Limit Trip [{id}]";
}
