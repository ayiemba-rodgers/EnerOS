package io.eneros.backend.edgegate;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Edge Gate", //
		description = "Checks the identity key of each Edge connection, and closes the connections of an Edge when its key is replaced or revoked.")
@interface Config {

	@AttributeDefinition(name = "Port", description = "The TLS proxy passes Edge connections to this port. It is open on this host only.")
	int port() default 8087;

	String webconsole_configurationFactory_nameHint() default "EnerOS Edge Gate";
}
