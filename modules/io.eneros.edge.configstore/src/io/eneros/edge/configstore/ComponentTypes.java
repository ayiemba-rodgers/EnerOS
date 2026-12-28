package io.eneros.edge.configstore;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import io.openems.common.types.EdgeConfig;

/** What this Edge knows about the types of its components. */
interface ComponentTypes {

	/**
	 * What matters here about one type.
	 *
	 * @param passwords    the settings that are marked as a password, in lower case
	 * @param canBeOff     true if a component of this type can be switched off
	 * @param isController true if the Scheduler can run a component of this type
	 */
	record Type(Set<String> passwords, boolean canBeOff, boolean isController) {
	}

	/** Returns null if the type is not known. */
	Type get(String name);

	static ComponentTypes of(Map<String, EdgeConfig.Factory> factories) {
		return name -> {
			final var factory = factories.get(name);
			if (factory == null) {
				return null;
			}
			final var passwords = new HashSet<String>();
			var canBeOff = false;
			for (var property : factory.getProperties()) {
				if (property.isPassword()) {
					passwords.add(property.getId().toLowerCase());
				}
				canBeOff |= property.getId().equals("enabled");
			}
			return new Type(passwords, canBeOff,
					Arrays.asList(factory.getNatureIds()).contains("io.openems.edge.controller.api.Controller"));
		};
	}
}
