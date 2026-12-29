package io.eneros.edge.clock;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Clock", //
		description = "Sets when the system clock of the Edge counts as synchronized.")
@interface Config {

	@AttributeDefinition(name = "Largest error [ms]", description = "The clock counts as synchronized while its estimated error is not larger. From 1 to 10000.")
	int maxErrorMillis() default ClockCheck.DEFAULT_MAX_ERROR_MILLIS;

	@AttributeDefinition(name = "Port of the time service", description = "The NTP port of the time service on this gateway.")
	int port() default ClockCheck.DEFAULT_PORT;

	String webconsole_configurationFactory_nameHint() default "EnerOS Clock";
}
