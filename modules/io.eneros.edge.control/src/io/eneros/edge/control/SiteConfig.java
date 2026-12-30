package io.eneros.edge.control;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Site", //
		description = "Records whether the site has a grid connection, and which meter measures it.")
@interface SiteConfig {

	@AttributeDefinition(name = "Component-ID", description = "Always _enerosSite")
	String id() default Site.ID;

	@AttributeDefinition(name = "Grid connection", description = "Is the site connected to the utility grid?")
	GridConnection gridConnection() default GridConnection.NOT_SET;

	@AttributeDefinition(name = "Utility grid meter", description = "ID of the meter that measures the utility grid, and no generator.")
	String gridMeter_id() default "";

	@AttributeDefinition(name = "Min grid voltage [V]", description = "Below this voltage between phase and neutral, the utility grid counts as absent. 0 switches the check off, for a meter that measures no voltage.")
	int minGridVoltage() default 180;

	@AttributeDefinition(name = "Generator meter behind the transfer switch", description = "ID of the meter of a generator that supplies the site instead of the utility grid. While it measures power, the utility grid counts as absent. Empty for a generator that runs in parallel with the grid.")
	String generatorMeter_id() default "";

	String webconsole_configurationFactory_nameHint() default "EnerOS Site";
}
