package io.eneros.backend.configdelivery;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Configuration Delivery", //
		description = "Holds configuration updates for the sites, and sends them.")
@interface Config {

	@AttributeDefinition(name = "Folder", description = "The folder of the updates. If empty, 'eneros/configuration' in the OpenEMS data folder.")
	String path() default "";

	@AttributeDefinition(name = "Waiting time", description = "How many days an update can wait for a site that is offline.")
	int waitingDays() default 7;

	@AttributeDefinition(name = "Waiting time of single sites", description = "Edge-ID and number of days, for example 'edge0=14'.")
	String[] waitingDaysOfSite() default {};

	String webconsole_configurationFactory_nameHint() default "EnerOS Configuration Delivery";
}
