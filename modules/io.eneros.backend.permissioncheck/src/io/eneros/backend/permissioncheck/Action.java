package io.eneros.backend.permissioncheck;

import static io.eneros.backend.directory.api.EnerosRole.COMMISSIONING_ENGINEER;
import static io.eneros.backend.directory.api.EnerosRole.OPERATOR;
import static io.eneros.backend.directory.api.EnerosRole.PLATFORM_ADMINISTRATOR;
import static io.eneros.backend.directory.api.EnerosRole.VIEWER;

import java.util.Collection;
import java.util.Set;

import io.eneros.backend.directory.api.EnerosRole;

/**
 * The role table of the Security and Access Control Plan, section 8.1. One
 * action for each row.
 */
enum Action {
	VIEW(VIEWER, OPERATOR, COMMISSIONING_ENGINEER, PLATFORM_ADMINISTRATOR), //
	EXPORT_HISTORY(VIEWER, OPERATOR, COMMISSIONING_ENGINEER, PLATFORM_ADMINISTRATOR), //
	RESPOND_TO_ALARMS(OPERATOR, COMMISSIONING_ENGINEER, PLATFORM_ADMINISTRATOR), //
	CONTROL(OPERATOR, COMMISSIONING_ENGINEER), //
	SAFE_STATE(OPERATOR, COMMISSIONING_ENGINEER), //
	CONFIGURE(COMMISSIONING_ENGINEER), //
	MANAGE_GATEWAY(COMMISSIONING_ENGINEER), //
	MANAGE_ACCESS(PLATFORM_ADMINISTRATOR), //
	/** The named backup approver holds no role, so a rule for this action needs its own check. */
	APPROVE_SECRETS(PLATFORM_ADMINISTRATOR), //
	SYSTEM_COMMAND();

	private final Set<EnerosRole> roles;

	private Action(EnerosRole... roles) {
		this.roles = Set.of(roles);
	}

	/**
	 * Checks if at least one of the roles allows this action.
	 *
	 * @param roles the roles of the user on the site
	 * @return true if it is allowed
	 */
	boolean isAllowedFor(Collection<EnerosRole> roles) {
		return roles.stream().anyMatch(this.roles::contains);
	}
}
