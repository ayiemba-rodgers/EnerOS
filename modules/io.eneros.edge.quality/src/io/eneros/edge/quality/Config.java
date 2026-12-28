package io.eneros.edge.quality;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Channel Quality", //
		description = "Sets after how many seconds without a new value a Channel is stale.")
@interface Config {

	@AttributeDefinition(name = "Seconds of asset classes", description = "Class, seconds of control-critical Channels, and seconds of other Channels, for example 'storage=5/60'. The classes are meter, storage, battery, inverter, charger, and other.")
	String[] secondsOfClass() default {};

	@AttributeDefinition(name = "Seconds of single Channels", description = "Channel address and seconds, for example 'meter0/ActivePower=10'.")
	String[] secondsOfChannel() default {};

	String webconsole_configurationFactory_nameHint() default "EnerOS Channel Quality";
}
