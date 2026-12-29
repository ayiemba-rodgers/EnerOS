package io.eneros.backend.permissioncheck;

import static io.eneros.backend.directory.api.EnerosRole.COMMISSIONING_ENGINEER;
import static io.eneros.backend.directory.api.EnerosRole.OPERATOR;
import static io.eneros.backend.directory.api.EnerosRole.PLATFORM_ADMINISTRATOR;
import static io.eneros.backend.directory.api.EnerosRole.VIEWER;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import io.eneros.backend.directory.api.EnerosRole;
import io.eneros.backend.permissioncheck.Policy.Decision;

class PolicyTest {

	private static final Set<EnerosRole> ALL = EnumSet.allOf(EnerosRole.class);

	private static Decision decide(Collection<EnerosRole> roles, String componentId, String method) {
		return Policy.decide(roles, new Request(componentId, method));
	}

	private static void assertAllowedOnlyFor(Set<EnerosRole> allowed, String componentId, String... methods) {
		for (var method : methods) {
			for (var role : EnerosRole.values()) {
				assertEquals(allowed.contains(role) ? Decision.ALLOWED : Decision.ROLE_NOT_ALLOWED,
						decide(Set.of(role), componentId, method), role + " " + method);
			}
			assertEquals(Decision.NO_ROLE, decide(Set.of(), componentId, method), method);
		}
	}

	@Test
	void followsTheRoleTable() {
		final var control = Set.of(OPERATOR, COMMISSIONING_ENGINEER);
		final var engineer = Set.of(COMMISSIONING_ENGINEER);
		final var administrator = Set.of(PLATFORM_ADMINISTRATOR);
		final var table = Map.of(//
				Action.VIEW, ALL, //
				Action.EXPORT_HISTORY, ALL, //
				Action.RESPOND_TO_ALARMS, Set.of(OPERATOR, COMMISSIONING_ENGINEER, PLATFORM_ADMINISTRATOR), //
				Action.CONTROL, control, //
				Action.SAFE_STATE, control, //
				Action.CONFIGURE, engineer, //
				Action.MANAGE_GATEWAY, engineer, //
				Action.MANAGE_ACCESS, administrator, //
				Action.APPROVE_SECRETS, administrator, //
				Action.SYSTEM_COMMAND, Set.<EnerosRole>of());
		assertEquals(Action.values().length, table.size());
		table.forEach((action, roles) -> {
			for (var role : EnerosRole.values()) {
				assertEquals(roles.contains(role), action.isAllowedFor(Set.of(role)), action + " " + role);
			}
		});
	}

	@Test
	void allowsOnlyTheRolesOfTheAction() {
		assertAllowedOnlyFor(ALL, null, "getEdgeConfig", "queryHistoricTimeseriesData",
				"queryHistoricTimeseriesEnergy", "queryHistoricTimeseriesEnergyPerPeriod",
				"queryHistoricTimeseriesExportXlxs");
		assertAllowedOnlyFor(ALL, "_componentManager", "getChannel", "getChannelsOfComponent",
				"getStateChannelsOfComponent", "getDigitalInputChannelsOfComponents");
		assertAllowedOnlyFor(ALL, "_energy", "getSchedule");
		assertAllowedOnlyFor(Set.of(COMMISSIONING_ENGINEER), "_componentManager", "getAllComponentFactories",
				"getPropertiesOfFactory", "channelExportXlsx");
		assertAllowedOnlyFor(Set.of(COMMISSIONING_ENGINEER), "_host", "getNetworkConfig", "getNetworkInfo",
				"setNetworkConfig", "getSystemUpdateState", "executeSystemUpdate", "executeSystemRestart");
		assertAllowedOnlyFor(Set.of(COMMISSIONING_ENGINEER), "_updateManager", "getUpdateables", "getUpdateState",
				"executeUpdate");
		assertAllowedOnlyFor(Set.of(COMMISSIONING_ENGINEER), "_enerosLimits", "enerosReleaseTrip");
		assertAllowedOnlyFor(Set.of(COMMISSIONING_ENGINEER), null, "enerosSubmitConfigUpdate",
				"enerosWithdrawConfigUpdate", "enerosGetConfigUpdates", "enerosGetConfiguration",
				"enerosExportSnapshot", "enerosRestoreSnapshot", "enerosMakeTemplate", "enerosLoadTemplate",
				"enerosEnterSecrets", "enerosReleaseControllers");
		assertAllowedOnlyFor(Set.of(PLATFORM_ADMINISTRATOR), null, "enerosGetAccess", "enerosAddRole",
				"enerosRemoveRole", "enerosIssueEdgeKey", "enerosRevokeEdgeKey");
		assertAllowedOnlyFor(Set.of(), "_host", "executeSystemCommand");
	}

	@Test
	void addsUpSeveralRoles() {
		assertEquals(Decision.ALLOWED,
				decide(Set.of(VIEWER, COMMISSIONING_ENGINEER), "_host", "executeSystemRestart"));
		assertEquals(Decision.ROLE_NOT_ALLOWED,
				decide(Set.of(VIEWER, OPERATOR, PLATFORM_ADMINISTRATOR), "_host", "executeSystemRestart"));
		assertEquals(Decision.ROLE_NOT_ALLOWED, decide(ALL, "_host", "executeSystemCommand"));
	}

	@Test
	void refusesAConfigurationChangeWithoutAVersion() {
		for (var method : List.of("createComponentConfig", "updateComponentConfig", "deleteComponentConfig")) {
			assertEquals(Decision.NO_VERSION, decide(ALL, null, method), method);
			assertEquals(Decision.NO_VERSION, decide(ALL, "_componentManager", method), method);
		}
		for (var method : List.of("addAppInstance", "updateAppInstance", "deleteAppInstance", "updateAppConfig")) {
			assertEquals(Decision.NO_VERSION, decide(ALL, "_appManager", method), method);
		}
		assertEquals(Decision.NO_VERSION, decide(ALL, "ctrl0", "addTask"));
	}

	@Test
	void refusesWhatHasNoRule() {
		for (var method : List.of("setChannelValue", "appCenter", "edgeRpc", "componentJsonApi", "authenticatedRpc",
				"setGridConnSchedule", "routes", "GetEdgeConfig", "getEdgeConfig ", "")) {
			assertEquals(Decision.NO_RULE, decide(ALL, null, method), method);
		}
		// An update goes to Edge only in its order, so never directly
		assertEquals(Decision.NO_RULE, decide(ALL, "_enerosConfig", "enerosConfigUpdate"));
		// A rule counts only for its own Component
		assertEquals(Decision.NO_RULE, decide(ALL, null, "executeSystemRestart"));
		assertEquals(Decision.NO_RULE, decide(ALL, null, "_host/executeSystemRestart"));
		assertEquals(Decision.NO_RULE, decide(ALL, "", "getEdgeConfig"));
		assertEquals(Decision.NO_RULE, decide(ALL, "ctrl0", "getEdgeConfig"));
		assertEquals(Decision.NO_RULE, decide(ALL, "_Host", "getNetworkConfig"));
	}
}
