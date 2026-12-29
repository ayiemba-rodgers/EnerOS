package io.eneros.edge.log;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Log", //
		description = "Sets the site in the log of this Edge, and how much of the log is kept.")
@interface Config {

	@AttributeDefinition(name = "Site-ID", description = "Is written in each log entry. Use the Site-ID of the directory on Backend.")
	String siteId() default "";

	@AttributeDefinition(name = "Number of files", description = "The oldest file is deleted first. From 2 to 100.")
	int files() default LogSettings.DEFAULT_FILES;

	@AttributeDefinition(name = "Size of a file [MB]", description = "From 1 to 100.")
	int megabytesPerFile() default LogSettings.DEFAULT_MEGABYTES;

	String webconsole_configurationFactory_nameHint() default "EnerOS Log";
}
