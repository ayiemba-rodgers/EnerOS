package io.eneros.edge.configstore;

import static io.eneros.edge.configstore.Files.file;
import static io.eneros.edge.configstore.ValidationTest.setting;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.ZoneId;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.eneros.edge.configstore.ComponentTypes.Setting;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.OpenemsType;

class ControlRulesTest {

	private static final String SELF = "EnerOS.Controller.One";
	private static final String LIMIT = "EnerOS.Controller.Two";
	private static final String OTHER = "Controller.Ess.FixActivePower";

	private static ComponentTypes.Type type(Set<String> natures, Setting... settings) {
		final var all = new TreeMap<String, Setting>();
		for (var s : settings) {
			all.put(s.name().toLowerCase(), s);
		}
		all.put("enabled", setting("enabled", OpenemsType.BOOLEAN, "true"));
		return new ComponentTypes.Type(Set.of(), true, natures, all);
	}

	private static Setting text(String name) {
		return setting(name, OpenemsType.STRING, "\"\"");
	}

	private static final ComponentTypes TYPES = name -> switch (name) {
	case "Core.Meta" -> type(Set.of(), text("timezone"));
	case SiteRules.SITE -> type(Set.of(), text("gridConnection"));
	case ControlRules.FIXED_ORDER, "Scheduler.AllAlphabetically" ->
		type(Set.of(ControlRules.SCHEDULER), setting("controllers.ids", OpenemsType.STRING, "[]"));
	case SELF, LIMIT, OTHER, "Controller.Symmetric.FixReactivePower", "Controller.Io.FixDigitalOutput",
			"Controller.HighLoadTimeslot" ->
		type(Set.of(ComponentTypes.Type.CONTROLLER), text("ess.id"), text("ess"), text("pvInverter.id"),
				text("startChannel"), text("outputChannelAddress"), text("inputChannelAddress"));
	case "Battery" -> type(Set.of(ControlRules.BATTERY), setting("readOnlyMode", OpenemsType.BOOLEAN, "false"),
			setting("controlMode", OpenemsType.STRING, "\"REMOTE\""), text("batteryInverter.id"));
	case "BatteryInverter" -> type(Set.of(), setting("readOnlyMode", OpenemsType.BOOLEAN, "false"));
	case "Cluster" -> type(Set.of(ControlRules.BATTERY), setting("ess.ids", OpenemsType.STRING, "[]"));
	case "Inverter" -> type(Set.of(ControlRules.INVERTER), setting("readOnly", OpenemsType.BOOLEAN, "true"));
	case "Meter", "Relay" -> type(Set.of());
	default -> null;
	};

	private static final Validation.Site SITE = new Validation.Site() {
		@Override
		public ZoneId timezone() {
			return null;
		}

		@Override
		public boolean isBuiltIn(String componentId) {
			return false;
		}

		@Override
		public Set<String> channelsOf(String componentId, String type) {
			return componentId.equals("io0") ? Set.of("Relay1", "Input1") : null;
		}

		@Override
		public Set<String> writableChannelsOf(String componentId, String type) {
			return Set.of("Relay1");
		}
	};

	private final Map<String, Dictionary<String, Object>> files = new TreeMap<>();

	private void add(String type, String id, Object... settings) {
		final var all = new Object[settings.length + 4];
		System.arraycopy(new Object[] { "id", id, "service.factoryPid", type }, 0, all, 0, 4);
		System.arraycopy(settings, 0, all, 4, settings.length);
		this.files.put(type + "." + id, file(type + "." + id, all));
	}

	private void order(String... controllers) {
		this.add(ControlRules.FIXED_ORDER, "scheduler0", "controllers.ids", controllers);
	}

	@BeforeEach
	void before() {
		this.files.put(SiteRules.SITE, file(SiteRules.SITE, "id", "_enerosSite", "gridConnection", "NO"));
		this.add("Battery", "ess0");
		this.add("Battery", "ess1");
		this.add("Inverter", "pv0", "readOnly", false);
		this.add("Relay", "io0");
		this.order("ctrl0", "ctrl1");
		this.add(SELF, "ctrl0", "ess.id", "ess0");
		this.add(LIMIT, "ctrl1", "ess.id", "ess0", "pvInverter.id", "pv0", "startChannel", "io0/Relay1");
	}

	private void assertFaults(String... expected) {
		assertEquals(List.of(expected),
				Validation.of(this.files, TYPES, SITE).stream().map(Object::toString).sorted().toList());
	}

	@Test
	void controllersOfDifferentTypesShareABattery() {
		this.assertFaults();
	}

	// ---- order ----

	@Test
	void everyEnabledControllerNeedsAPlace() {
		this.order("ctrl0");
		this.assertFaults("place in the Scheduler of ctrl1 is missing");
		this.add(LIMIT, "ctrl1", "ess.id", "ess0", "enabled", false);
		this.assertFaults();
		this.files.remove(ControlRules.FIXED_ORDER + ".scheduler0");
		this.assertFaults("place in the Scheduler of ctrl0 is missing");
	}

	@Test
	void oneSchedulerRunsTheControllers() {
		this.add(ControlRules.FIXED_ORDER, "scheduler1", "controllers.ids", new String[] { "ctrl0" });
		this.assertFaults("(type) of scheduler1 is a second Scheduler");
		this.add(ControlRules.FIXED_ORDER, "scheduler1", "enabled", false);
		this.assertFaults();
		this.add("Scheduler.AllAlphabetically", "scheduler2");
		this.assertFaults("(type) of scheduler2 is not Scheduler.FixedOrder");
	}

	@Test
	void aNewControllerAndItsPlaceComeTogether() {
		final var before = Map.copyOf(this.files);
		this.add("Controller.Io.FixDigitalOutput", "ctrl2", "outputChannelAddress", "io0/Relay2");
		assertThrows(OpenemsException.class, () -> Validation.refuseNew(before, this.files, TYPES, SITE));
		this.add("Controller.Io.FixDigitalOutput", "ctrl2");
		this.order("ctrl0", "ctrl1", "ctrl2");
		assertDoesNotThrow(() -> Validation.refuseNew(before, this.files, TYPES, SITE));
	}

	// ---- setpoints that can be written ----

	@Test
	void theDeviceMustBeControllable() {
		this.add("Meter", "meter0");
		this.add(SELF, "ctrl0", "ess.id", "meter0");
		this.add(LIMIT, "ctrl1", "pvInverter.id", "ess0");
		this.assertFaults("ess.id of ctrl0 names no battery that can be controlled",
				"pvInverter.id of ctrl1 names no solar inverter that can be controlled");
	}

	@Test
	void aDeviceMustNotBeReadOnly() {
		this.add("Inverter", "pv0"); // from the default of its type
		this.assertFaults("readOnly of pv0 is on, but a Controller controls it");
		this.add("Inverter", "pv0", "readOnly", false);
		this.add("Battery", "ess0", "ReadOnlyMode", true);
		this.assertFaults("readOnlyMode of ess0 is on, but a Controller controls it");
		this.add("Battery", "ess0", "controlMode", "INTERNAL");
		this.assertFaults("controlMode of ess0 is INTERNAL, but a Controller controls it");
		this.add("Battery", "ess0", "batteryInverter.id", "inverter0");
		this.add("BatteryInverter", "inverter0", "readOnlyMode", true);
		this.assertFaults("readOnlyMode of inverter0 is on, but a Controller controls it");
	}

	@Test
	void aDeviceThatNoControllerUsesMayBeReadOnly() {
		this.add("Inverter", "pv1");
		this.add("Battery", "ess1", "readOnlyMode", true);
		this.assertFaults();
	}

	@Test
	void everyPartOfAClusterIsChecked() {
		this.add("Cluster", "cluster0", "ess.ids", new String[] { "ess0", "ess1" });
		this.add("Battery", "ess1", "readOnlyMode", true);
		this.add(SELF, "ctrl0", "ess.id", "cluster0");
		this.add(LIMIT, "ctrl1", "ess.id", "cluster0");
		this.assertFaults("readOnlyMode of ess1 is on, but a Controller controls it");
	}

	@Test
	void aChannelMustBeWritable() {
		this.add(LIMIT, "ctrl1", "startChannel", "io0/Input1", "inputChannelAddress", "io0/Input1");
		this.assertFaults("startChannel of ctrl1 names a Channel that cannot be written");
	}

	// ---- assets that are controlled twice ----

	@Test
	void twoControllersOfOneTypeNeedDifferentBatteries() {
		this.order("ctrl0", "ctrl1", "ctrl2");
		this.add(SELF, "ctrl2", "ess.id", "ess0");
		this.assertFaults("ess.id of ctrl2 names an asset that ctrl0 controls");
		this.add(SELF, "ctrl2", "ess.id", "ess1");
		this.assertFaults();
	}

	@ParameterizedTest
	@ValueSource(strings = { "ess.id", "ess" })
	void aControllerOfOpenemsMustNotUseTheBattery(String setting) {
		this.order("a0", "ctrl0", "ctrl1");
		this.add(OTHER, "a0", setting, "ess0");
		this.assertFaults(setting + " of a0 names an asset that ctrl0 controls",
				setting + " of a0 names an asset that ctrl1 controls");
		this.add(OTHER, "a0", setting, "ess1");
		this.assertFaults();
		this.add(OTHER, "a0", setting, "ess0", "enabled", false);
		this.assertFaults();
	}

	@Test
	void reactivePowerAloneIsAllowed() {
		this.order("ctrl0", "ctrl1", "ctrl2");
		this.add("Controller.Symmetric.FixReactivePower", "ctrl2", "ess.id", "ess0");
		this.assertFaults();
	}

	@Test
	void anotherControllerMustNotWriteTheChannel() {
		this.order("ctrl0", "ctrl1", "ctrl2");
		this.add("Controller.Io.FixDigitalOutput", "ctrl2", "outputChannelAddress", "io0/Relay1");
		this.assertFaults("outputChannelAddress of ctrl2 names an asset that ctrl1 controls");
		// A Channel of a device that is controlled
		this.add("Controller.Io.FixDigitalOutput", "ctrl2", "outputChannelAddress", "pv0/ActivePowerLimit");
		this.assertFaults("outputChannelAddress of ctrl2 names an asset that ctrl1 controls");
		this.add("Controller.Io.FixDigitalOutput", "ctrl2", "inputChannelAddress", "io0/Relay1");
		this.assertFaults();
	}

	@Test
	void aBatteryIsControlledAloneOrInACluster() {
		this.add("Cluster", "cluster0", "ess.ids", new String[] { "ess0", "ess1" });
		this.add(SELF, "ctrl0", "ess.id", "cluster0");
		this.assertFaults("ess.id of ctrl1 names an asset that ctrl0 controls");
		this.add(LIMIT, "ctrl1", "ess.id", "cluster0");
		this.assertFaults();
	}

	@Test
	void controllersOfOpenemsAloneAreNotCompared() {
		this.order("ctrl0", "ctrl1", "a0", "a1");
		this.add(OTHER, "a0", "ess.id", "ess1");
		this.add(OTHER, "a1", "ess.id", "ess1");
		this.assertFaults();
	}
}
