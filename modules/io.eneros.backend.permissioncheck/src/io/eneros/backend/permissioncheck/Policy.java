package io.eneros.backend.permissioncheck;

import static java.util.Map.entry;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

import io.eneros.backend.directory.api.EnerosRole;

/**
 * The allow-list: a request without a rule is refused. Each EnerOS feature that
 * adds a UI request adds its rule here. See the Security and Access Control Plan,
 * section 8.4.
 */
final class Policy {

	enum Decision {
		ALLOWED, NO_ROLE, ROLE_NOT_ALLOWED, NO_VERSION, NO_RULE
	}

	private static final String COMPONENTS = "_componentManager";
	private static final String HOST = "_host";
	private static final String UPDATES = "_updateManager";
	/** The hardware limits module on Edge. */
	private static final String LIMITS = "_enerosLimits";

	private static final Map<Request, Action> RULES = Map.ofEntries(//
			entry(site("getEdgeConfig"), Action.VIEW), //
			entry(site("queryHistoricTimeseriesData"), Action.VIEW), //
			entry(site("queryHistoricTimeseriesEnergy"), Action.VIEW), //
			entry(site("queryHistoricTimeseriesEnergyPerPeriod"), Action.VIEW), //
			entry(site("queryHistoricTimeseriesExportXlxs"), Action.EXPORT_HISTORY), //

			entry(new Request(COMPONENTS, "getChannel"), Action.VIEW), //
			entry(new Request(COMPONENTS, "getChannelsOfComponent"), Action.VIEW), //
			entry(new Request(COMPONENTS, "getStateChannelsOfComponent"), Action.VIEW), //
			entry(new Request(COMPONENTS, "getDigitalInputChannelsOfComponents"), Action.VIEW), //
			entry(new Request("_energy", "getSchedule"), Action.VIEW), //

			entry(new Request(COMPONENTS, "getAllComponentFactories"), Action.CONFIGURE), //
			entry(new Request(COMPONENTS, "getPropertiesOfFactory"), Action.CONFIGURE), //
			entry(new Request(COMPONENTS, "channelExportXlsx"), Action.CONFIGURE), //

			entry(new Request(HOST, "getNetworkConfig"), Action.MANAGE_GATEWAY), //
			entry(new Request(HOST, "getNetworkInfo"), Action.MANAGE_GATEWAY), //
			entry(new Request(HOST, "setNetworkConfig"), Action.MANAGE_GATEWAY), //
			entry(new Request(HOST, "getSystemUpdateState"), Action.MANAGE_GATEWAY), //
			entry(new Request(HOST, "executeSystemUpdate"), Action.MANAGE_GATEWAY), //
			entry(new Request(HOST, "executeSystemRestart"), Action.MANAGE_GATEWAY), //
			entry(new Request(UPDATES, "getUpdateables"), Action.MANAGE_GATEWAY), //
			entry(new Request(UPDATES, "getUpdateState"), Action.MANAGE_GATEWAY), //
			entry(new Request(UPDATES, "executeUpdate"), Action.MANAGE_GATEWAY), //

			entry(site(ConfigRequests.SUBMIT), Action.CONFIGURE), //
			entry(site(ConfigRequests.WITHDRAW), Action.CONFIGURE), //
			entry(site(ConfigRequests.GET_UPDATES), Action.CONFIGURE), //
			entry(site(ConfigRequests.GET_CONFIGURATION), Action.CONFIGURE), //
			entry(site(ConfigRequests.EXPORT_SNAPSHOT), Action.CONFIGURE), //
			entry(site(ConfigRequests.RESTORE_SNAPSHOT), Action.CONFIGURE), //
			entry(site(ConfigRequests.MAKE_TEMPLATE), Action.CONFIGURE), //
			entry(site(ConfigRequests.LOAD_TEMPLATE), Action.CONFIGURE), //
			entry(site(ConfigRequests.ENTER_SECRETS), Action.CONFIGURE), //
			entry(site(ConfigRequests.RELEASE_CONTROLLERS), Action.CONFIGURE), //

			entry(new Request(LIMITS, "enerosReleaseTrip"), Action.CONFIGURE), //

			entry(site(DirectoryRequests.GET_ACCESS), Action.MANAGE_ACCESS), //
			entry(site(DirectoryRequests.ADD_ROLE), Action.MANAGE_ACCESS), //
			entry(site(DirectoryRequests.REMOVE_ROLE), Action.MANAGE_ACCESS), //
			entry(site(DirectoryRequests.ISSUE_KEY), Action.MANAGE_ACCESS), //
			entry(site(DirectoryRequests.REVOKE_KEY), Action.MANAGE_ACCESS), //

			entry(new Request(HOST, "executeSystemCommand"), Action.SYSTEM_COMMAND));

	/**
	 * Requests of OpenEMS that change the configuration without naming a version.
	 * They have no rule and would be refused anyway. This list only gives the user
	 * the reason.
	 */
	private static final Set<String> WITHOUT_VERSION = Set.of(//
			"createComponentConfig", "updateComponentConfig", "deleteComponentConfig", //
			"addAppInstance", "updateAppInstance", "deleteAppInstance", "updateAppConfig", //
			"addTask", "updateTask", "deleteTask", "switchEvcsEvse");

	/** The requests that only read. Every other allowed request is recorded. */
	private static final Set<Request> READS = Set.of(//
			site("getEdgeConfig"), site("queryHistoricTimeseriesData"), site("queryHistoricTimeseriesEnergy"),
			site("queryHistoricTimeseriesEnergyPerPeriod"), site("queryHistoricTimeseriesExportXlxs"), //
			new Request(COMPONENTS, "getChannel"), new Request(COMPONENTS, "getChannelsOfComponent"),
			new Request(COMPONENTS, "getStateChannelsOfComponent"),
			new Request(COMPONENTS, "getDigitalInputChannelsOfComponents"),
			new Request(COMPONENTS, "getAllComponentFactories"), new Request(COMPONENTS, "getPropertiesOfFactory"),
			new Request(COMPONENTS, "channelExportXlsx"), new Request("_energy", "getSchedule"), //
			new Request(HOST, "getNetworkConfig"), new Request(HOST, "getNetworkInfo"),
			new Request(HOST, "getSystemUpdateState"), new Request(UPDATES, "getUpdateables"),
			new Request(UPDATES, "getUpdateState"), site(DirectoryRequests.GET_ACCESS),
			site(ConfigRequests.GET_UPDATES), site(ConfigRequests.GET_CONFIGURATION));

	private Policy() {
	}

	private static Request site(String method) {
		return new Request(null, method);
	}

	/**
	 * Decides on a request.
	 *
	 * @param roles   the roles of the user on the site
	 * @param request the {@link Request}
	 * @return the {@link Decision}
	 */
	static Decision decide(Collection<EnerosRole> roles, Request request) {
		if (roles.isEmpty()) {
			return Decision.NO_ROLE;
		}
		final var action = RULES.get(request);
		if (action != null) {
			return action.isAllowedFor(roles) ? Decision.ALLOWED : Decision.ROLE_NOT_ALLOWED;
		}
		return WITHOUT_VERSION.contains(request.method()) ? Decision.NO_VERSION : Decision.NO_RULE;
	}

	/**
	 * Checks if an allowed request only reads data.
	 *
	 * @param request the {@link Request}
	 * @return true if it does
	 */
	static boolean isRead(Request request) {
		return READS.contains(request);
	}
}
