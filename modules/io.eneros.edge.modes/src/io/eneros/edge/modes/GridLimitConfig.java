package io.eneros.edge.modes;

import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

import io.eneros.edge.control.api.Mode;

@ObjectClassDefinition(//
		name = "EnerOS Controller Grid Limit", //
		description = "Keeps the power at the utility grid meter within an import and an export limit, by limiting a battery.")
@interface GridLimitConfig {

	@AttributeDefinition(name = "Component-ID", description = "Unique ID of this Component")
	String id() default "ctrlGridLimit0";

	@AttributeDefinition(name = "Alias", description = "Human-readable name of this Component; defaults to Component-ID")
	String alias() default "";

	@AttributeDefinition(name = "Is enabled?", description = "Is this Component enabled? Use the mode to switch the Controller off.")
	boolean enabled() default true;

	@AttributeDefinition(name = "Mode", description = "Automatic, manual with a fixed range, or off")
	Mode mode() default Mode.OFF;

	@AttributeDefinition(name = "Ess-ID", description = "ID of the battery.")
	String ess_id();

	@AttributeDefinition(name = "Import limit [W]", description = "The highest power that the site may take from the utility grid. -1 is no limit.")
	int importLimit() default GridLimit.NO_LIMIT;

	@AttributeDefinition(name = "Export limit [W]", description = "The highest power that the site may feed into the utility grid, as a positive number. 0 allows no export. -1 is no limit.")
	int exportLimit() default GridLimit.NO_LIMIT;

	@AttributeDefinition(name = "Warning delay [s]", description = "A warning is shown when a limit has been exceeded for this time without a break.")
	int warningDelay() default 60;

	@AttributeDefinition(name = "Manual lowest power [W]", description = "The lowest power of the battery in manual mode. Negative charges.")
	int manualMinPower() default 0;

	@AttributeDefinition(name = "Manual highest power [W]", description = "The highest power of the battery in manual mode. Positive discharges.")
	int manualMaxPower() default 0;

	String webconsole_configurationFactory_nameHint() default "EnerOS Controller Grid Limit [{id}]";
}
