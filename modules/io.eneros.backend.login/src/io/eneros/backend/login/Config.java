package io.eneros.backend.login;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Login", //
		description = "Logs users in on Keycloak's own page, and ends their sessions.")
@interface Config {

	@AttributeDefinition(name = "Keycloak address", description = "Without the realm, for example https://login.example.com")
	String keycloakUrl();

	@AttributeDefinition(name = "Keycloak realm")
	String realm() default "eneros";

	@AttributeDefinition(name = "UI address", description = "The address that users open, for example https://eneros.example.com")
	String uiUrl();

	@AttributeDefinition(name = "Client ID")
	String clientId() default "eneros";

	@AttributeDefinition(name = "Client secret", type = AttributeType.PASSWORD)
	String clientSecret();

	String webconsole_configurationFactory_nameHint() default "EnerOS Login";
}
