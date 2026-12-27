package io.eneros.backend.directory;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Directory", //
		description = "Holds the sites, the Edge identity keys, and the role of each user on each site.")
@interface Config {

	@AttributeDefinition(name = "Folder", description = "The folder of the directory. If empty, 'eneros/directory' in the OpenEMS data folder.")
	String path() default "";

	@AttributeDefinition(name = "Edge listener", description = "The address of the Edge listener on this host. New sites are sent there.")
	String listenerUri() default "ws://localhost:8081";

	String webconsole_configurationFactory_nameHint() default "EnerOS Directory";
}
