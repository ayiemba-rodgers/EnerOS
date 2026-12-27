package io.eneros.backend.directory.api;

import java.util.Collection;

import io.openems.common.session.Role;

/**
 * The four EnerOS roles. See the Security and Access Control Plan, sections 8.1
 * and 8.4.
 */
public enum EnerosRole {
	VIEWER(Role.GUEST), //
	OPERATOR(Role.OWNER), //
	COMMISSIONING_ENGINEER(Role.ADMIN), //
	PLATFORM_ADMINISTRATOR(Role.GUEST);

	private final Role openemsRole;

	private EnerosRole(Role openemsRole) {
		this.openemsRole = openemsRole;
	}

	/**
	 * Gets the OpenEMS role for the roles of one user on one site.
	 *
	 * @param roles the EnerOS roles
	 * @return the highest OpenEMS role, or null if there is no role
	 */
	public static Role toOpenemsRole(Collection<EnerosRole> roles) {
		Role result = null;
		for (var role : roles) {
			if (result == null || role.openemsRole.isAtLeast(result)) {
				result = role.openemsRole;
			}
		}
		return result;
	}
}
