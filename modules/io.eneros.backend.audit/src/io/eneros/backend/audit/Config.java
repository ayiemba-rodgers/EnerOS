package io.eneros.backend.audit;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.AttributeType;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

@ObjectClassDefinition(//
		name = "EnerOS Audit Store", //
		description = "Records logins, refused actions, and changes to roles and credentials.")
@interface Config {

	@AttributeDefinition(name = "Folder", description = "The folder of the audit records. If empty, 'eneros/audit' in the OpenEMS data folder.")
	String path() default "";

	@AttributeDefinition(name = "Months to keep", description = "Older records are deleted.")
	int retentionMonths() default 24;

	@AttributeDefinition(name = "Keycloak address", description = "Without the realm, for example https://login.example.com. If empty, no login is recorded.")
	String keycloakUrl() default "";

	@AttributeDefinition(name = "Keycloak realm")
	String realm() default "eneros";

	@AttributeDefinition(name = "Client ID", description = "The Keycloak client that may read the login events.")
	String clientId() default "eneros-audit";

	@AttributeDefinition(name = "Client secret", type = AttributeType.PASSWORD)
	String clientSecret() default "";

	String webconsole_configurationFactory_nameHint() default "EnerOS Audit Store";
}
