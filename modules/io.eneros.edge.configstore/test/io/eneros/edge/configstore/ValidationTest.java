package io.eneros.edge.configstore;

import static io.eneros.edge.configstore.Files.file;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.google.gson.JsonParser;

import io.eneros.edge.configstore.ComponentTypes.Setting;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.OpenemsType;

class ValidationTest {

	static Setting setting(String name, OpenemsType type, String defaultValue, String... options) {
		return new Setting(name, type, defaultValue.startsWith("["), Set.of(options),
				JsonParser.parseString(defaultValue));
	}

	static ComponentTypes.Type type(boolean isController, Set<String> passwords, Setting... settings) {
		final var all = new TreeMap<String, Setting>();
		for (var s : settings) {
			all.put(s.name().toLowerCase(), s);
		}
		all.put("enabled", setting("enabled", OpenemsType.BOOLEAN, "true"));
		return new ComponentTypes.Type(passwords, true, isController ? Set.of(ComponentTypes.Type.CONTROLLER) : Set.of(),
				all);
	}

	private static final ComponentTypes TYPES = name -> switch (name) {
	case "Meter" -> type(false, Set.of(), setting("port", OpenemsType.INTEGER, "502"),
			setting("small", OpenemsType.SHORT, "1"), setting("big", OpenemsType.LONG, "1"),
			setting("factor", OpenemsType.DOUBLE, "1"), setting("kind", OpenemsType.STRING, "\"GRID\"", "GRID", "PRODUCTION"),
			setting("numbers", OpenemsType.INTEGER, "[]"), setting("kinds", OpenemsType.STRING, "[]", "A", "B"),
			setting("minuend.id", OpenemsType.STRING, "null"), setting("alias", OpenemsType.STRING, "\"\""));
	case "Controller" -> type(true, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("meter.id", OpenemsType.STRING, "\"\""), setting("inputChannelAddress", OpenemsType.STRING, "null"));
	case "Scheduler" -> type(false, Set.of(), setting("controllers.ids", OpenemsType.STRING, "[]"));
	case "Core.Meta" -> type(false, Set.of(), setting("timezone", OpenemsType.STRING, "\"\""));
	default -> null;
	};

	private static final class FakeSite implements Validation.Site {
		private ZoneId timezone = ZoneId.of("Africa/Nairobi");

		@Override
		public ZoneId timezone() {
			return this.timezone;
		}

		@Override
		public boolean isBuiltIn(String id) {
			return id.equals("_sum");
		}

		@Override
		public Set<String> channelsOf(String id, String type) {
			return id.equals("meter0") || id.equals("_sum") ? Set.of("ActivePower") : null;
		}

		@Override
		public Set<String> writableChannelsOf(String id, String type) {
			return id.equals("meter0") ? Set.of("ActivePower") : Set.of();
		}
	}

	private final Map<String, Dictionary<String, Object>> files = new TreeMap<>();
	private final FakeSite site = new FakeSite();

	private void add(String type, String id, Object... settings) {
		final var all = new Object[settings.length + 4];
		System.arraycopy(new Object[] { "id", id, "service.factoryPid", type }, 0, all, 0, 4);
		System.arraycopy(settings, 0, all, 4, settings.length);
		this.files.put(type + "." + id, file(type + "." + id, all));
	}

	@BeforeEach
	void before() {
		this.files.put("Core.Meta", file("Core.Meta", "id", "_meta", "timezone", "Africa/Nairobi"));
		this.add("Meter", "meter0");
	}

	private List<String> faults() {
		return Validation.of(this.files, TYPES, this.site).stream().map(Object::toString).toList();
	}

	private void assertFault(String expected) {
		assertEquals(List.of(expected), this.faults());
	}

	@Test
	void acceptsAValidConfiguration() {
		this.add("Meter", "meter1", "port", 502, "small", (short) 3, "big", 7L, "factor", 1.5f, "kind", "PRODUCTION",
				"numbers", new Integer[] { 1, 2 }, "enabled", false, "unknownSetting", "x");
		// OpenEMS reads these from a text too
		this.add("Meter", "meter2", "port", "502", "factor", "1.5", "enabled", "true", "big", 5.0);
		this.add("Controller", "ctrl0", "ess.id", "meter1", "meter.id", "", "inputChannelAddress", "_sum/ActivePower");
		this.add("Scheduler", "scheduler0", "controllers.ids", new String[] { "ctrl0" });
		assertEquals(List.of(), this.faults());
	}

	@Test
	void acceptsAnEmptyListAndAnOptionalComponent() {
		this.add("Meter", "meter1", "kinds", new String[] { "" }, "numbers", new String[] { "" }, "minuend.id", "");
		assertEquals(List.of(), this.faults());
		this.add("Meter", "meter1", "kinds", new String[] { "A", "C" });
		this.assertFault("kinds of meter1 is not one of the allowed values");
	}

	@ParameterizedTest
	@CsvSource({ "port,abc,is not a whole number in the range", "port,'',is not a whole number in the range",
			"port,5.5,is not a whole number in the range", "port,3000000000,is not a whole number in the range",
			"small,40000,is not a whole number in the range", "factor,abc,is not a number",
			"enabled,maybe,is not true or false", "kind,grid,is not one of the allowed values" })
	void findsAWrongValue(String name, String value, String text) {
		this.add("Meter", "meter1", name, value);
		this.assertFault(name + " of meter1 " + text);
	}

	@Test
	void findsAWrongJavaType() {
		this.add("Meter", "meter1", "port", true);
		this.assertFault("port of meter1 is not a whole number in the range");
		this.add("Meter", "meter1", "port", new Integer[] { 1, 2 });
		this.assertFault("port of meter1 holds more than one value");
		this.add("Meter", "meter1", "numbers", new String[] { "1", "x" });
		this.assertFault("numbers of meter1 is not a whole number in the range");
	}

	@Test
	void findsAMissingComponentOrChannel() {
		this.add("Controller", "ctrl0", "ess.id", "ess9");
		this.assertFault("ess.id of ctrl0 names a component that does not exist");
		this.add("Controller", "ctrl0", "ess.id", "");
		this.assertFault("ess.id of ctrl0 is empty");
		this.add("Controller", "ctrl0");
		this.assertFault("ess.id of ctrl0 is missing");
		this.add("Controller", "ctrl0", "ess.id", "meter0", "inputChannelAddress", "meter0/Nothing");
		this.assertFault("inputChannelAddress of ctrl0 names a Channel that does not exist");
		this.add("Controller", "ctrl0", "ess.id", "meter0", "inputChannelAddress", "io0/Relay");
		this.assertFault("inputChannelAddress of ctrl0 names a component that does not exist");
		this.files.remove("Controller.ctrl0");
		this.add("Scheduler", "scheduler0", "controllers.ids", new String[] { "ctrl9" });
		this.assertFault("controllers.ids of scheduler0 names a component that does not exist");
	}

	@Test
	void findsADuplicateIdAndAnUnknownType() {
		this.files.put("Meter.other", file("Meter.other", "service.factoryPid", "Meter", "id", "meter0"));
		this.assertFault("id of meter0 is used twice");
		this.files.remove("Meter.other");
		this.add("Nothing", "x0");
		this.assertFault("(type) of x0 does not exist on this Edge");
	}

	@ParameterizedTest
	@CsvSource({ "'',is missing", "+03:00,'is not a named timezone, such as Africa/Nairobi'",
			"Africa/Nowhere,'is not a named timezone, such as Africa/Nairobi'",
			"Europe/Berlin,does not match the timezone of the Edge operating system" })
	void findsAWrongTimezone(String timezone, String text) {
		this.files.put("Core.Meta", file("Core.Meta", "id", "_meta", "timezone", timezone));
		this.assertFault("timezone of _meta " + text);
	}

	@Test
	void aMissingSiteConfigurationHasNoTimezone() {
		this.files.remove("Core.Meta");
		this.assertFault("timezone of _meta is missing");
	}

	// ---- changes ----

	private void change(String... operations) throws Exception {
		final var request = UpdateRequest.from(JsonParser.parseString(("{'updateId':'u','basedOn':'1-a','operations':["
				+ String.join(",", operations) + "]}").replace('\'', '"')).getAsJsonObject());
		Validation.refuseNew(this.files, request.after(this.files, _ -> null), TYPES, this.site);
	}

	private static String update(String id, String name, String value) {
		return "{'method':'updateComponentConfig','params':{'componentId':'" + id + "','properties':[{'name':'" + name
				+ "','value':" + value + "}]}}";
	}

	private static String delete(String id) {
		return "{'method':'deleteComponentConfig','params':{'componentId':'" + id + "'}}";
	}

	private static String create(String type, String id, String name, String value) {
		return "{'method':'createComponentConfig','params':{'factoryPid':'" + type + "','properties':[{'name':'id','value':'"
				+ id + "'},{'name':'" + name + "','value':" + value + "}]}}";
	}

	@Test
	void refusesAFaultInAnUpdateWithoutItsValue() {
		final var message = assertThrows(OpenemsException.class, () -> this.change(update("meter0", "port", "'s3cret'")))
				.getMessage();
		assertEquals("The configuration is not valid: port of meter0 is not a whole number in the range", message);
		assertFalse(message.contains("s3cret"));
		assertThrows(OpenemsException.class, () -> this.change(create("Controller", "ctrl0", "ess.id", "'ess9'")));
		assertThrows(OpenemsException.class, () -> this.change(update("_meta", "timezone", "'Europe/Berlin'")));
	}

	@Test
	void aDeletedComponentMustNotBeNeeded() throws Exception {
		this.add("Controller", "ctrl0", "ess.id", "meter0");
		assertThrows(OpenemsException.class, () -> this.change(delete("meter0")));
		assertDoesNotThrow(() -> this.change(delete("ctrl0"), delete("meter0")));
	}

	@Test
	void theOrderInAnUpdateDoesNotMatter() {
		assertDoesNotThrow(() -> this.change(create("Controller", "ctrl0", "ess.id", "'meter5'"),
				create("Meter", "meter5", "port", "503")));
	}

	@Test
	void anOldFaultBlocksNoOtherChange() {
		this.add("Meter", "meter1", "port", "abc");
		assertDoesNotThrow(() -> this.change(update("meter0", "port", "503")));
		assertDoesNotThrow(() -> this.change(update("meter1", "kind", "'GRID'")));
		assertDoesNotThrow(() -> this.change(update("meter1", "port", "503")));
		// Another wrong value is a new fault
		assertThrows(OpenemsException.class, () -> this.change(update("meter1", "port", "'def'")));
	}

	@Test
	void theChannelsOfAChangedComponentAreNotKnownYet() {
		final var controller = create("Controller", "ctrl0", "ess.id", "'meter0'").replace("}]}}",
				"},{'name':'inputChannelAddress','value':'meter0/New'}]}}");
		assertThrows(OpenemsException.class, () -> this.change(controller));
		assertDoesNotThrow(() -> this.change(update("meter0", "port", "503"), controller));
	}

	@Test
	void namesOnlySomeOfManyFaults() {
		final var many = new String[25];
		for (var i = 0; i < many.length; i++) {
			many[i] = create("Meter", "m" + i, "port", "'x'");
		}
		assertTrue(assertThrows(OpenemsException.class, () -> this.change(many)).getMessage().endsWith("; and 5 more"));
	}

	@Test
	void anUpdateLeavesTheFilesAsTheyAre() throws Exception {
		final var before = this.files.toString();
		this.change(update("meter0", "PORT", "503"), update("meter0", "alias", "null"));
		assertEquals(before, this.files.toString());
	}

	// ---- hardware limits ----

	private static final ComponentTypes WITH_LIMITS = name -> switch (name) {
	case LimitRules.BATTERY -> type(false, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("maxChargePower", OpenemsType.INTEGER, "null"),
			setting("maxDischargePower", OpenemsType.INTEGER, "null"), setting("minSoc", OpenemsType.INTEGER, "null"),
			setting("maxSoc", OpenemsType.INTEGER, "null"));
	case LimitRules.SETPOINT -> type(false, Set.of(), setting("channel", OpenemsType.STRING, "null"),
			setting("lowerLimit", OpenemsType.INTEGER, "null"), setting("upperLimit", OpenemsType.INTEGER, "null"));
	case LimitRules.SWITCH -> type(false, Set.of(), setting("channel", OpenemsType.STRING, "null"),
			setting("secondsBetweenChanges", OpenemsType.INTEGER, "null"));
	case LimitRules.TRIP -> type(false, Set.of(), setting("tripChannels", OpenemsType.STRING, "[]"));
	case "PvController" -> type(true, Set.of(), setting("pvInverter.id", OpenemsType.STRING, "null"));
	case "Cluster" -> type(false, Set.of(), setting("ess.ids", OpenemsType.STRING, "[]"));
	default -> TYPES.get(name);
	};

	private void addBatteryLimit(String id, String ess, Object charge, Object minSoc, Object maxSoc) {
		this.add(LimitRules.BATTERY, id, "ess.id", ess, "maxChargePower", charge, "maxDischargePower", 3000, "minSoc",
				minSoc, "maxSoc", maxSoc);
	}

	private void assertLimitFaults(String... expected) {
		assertEquals(List.of(expected),
				Validation.of(this.files, WITH_LIMITS, this.site).stream().map(Object::toString).sorted().toList());
	}

	@Test
	void aBatteryThatAControllerUsesNeedsLimits() {
		this.add("Controller", "ctrl0", "ess.id", "meter0", "inputChannelAddress", "");
		this.assertLimitFaults("hardware limit of meter0 is missing");
		this.addBatteryLimit("limit0", "meter0", 3000, 10, 90);
		this.assertLimitFaults();
		this.add(LimitRules.BATTERY, "limit0", "ess.id", "meter0", "maxChargePower", 1, "maxDischargePower", 1,
				"minSoc", 10, "maxSoc", 90, "enabled", false);
		this.assertLimitFaults("hardware limit of meter0 is missing");
		this.add("Controller", "ctrl0", "ess.id", "meter0", "inputChannelAddress", "", "enabled", false);
		this.assertLimitFaults();
	}

	@Test
	void everyBatteryOfAClusterNeedsLimits() {
		this.add("Meter", "meter1");
		this.add("Cluster", "cluster0", "ess.ids", new String[] { "meter0", "meter1" });
		this.add("Controller", "ctrl0", "ess.id", "cluster0", "inputChannelAddress", "");
		this.addBatteryLimit("limit0", "meter0", 3000, 10, 90);
		this.assertLimitFaults("hardware limit of meter1 is missing");
	}

	@Test
	void aSolarInverterThatAControllerUsesNeedsALimit() {
		this.add("PvController", "ctrl0", "pvInverter.id", "meter1");
		this.add("Meter", "meter1");
		this.assertLimitFaults("hardware limit of meter1 is missing");
		this.add(LimitRules.SETPOINT, "limit0", "channel", "meter1/Other", "lowerLimit", 0, "upperLimit", 80);
		this.assertLimitFaults("hardware limit of meter1 is missing");
		this.add(LimitRules.SETPOINT, "limit1", "channel", "meter1/ActivePowerLimit", "lowerLimit", 0, "upperLimit",
				8000);
		this.assertLimitFaults();
	}

	@Test
	void refusesLimitsThatMakeNoSense() {
		this.addBatteryLimit("limit0", "meter0", -1, 90, 90);
		this.assertLimitFaults("maxChargePower of limit0 is not in the allowed range",
				"maxSoc of limit0 is not above minSoc");
		this.addBatteryLimit("limit0", "meter0", 3000, 10, 101);
		this.assertLimitFaults("maxSoc of limit0 is not in the allowed range");
		this.add(LimitRules.BATTERY, "limit0", "ess.id", "meter0", "minSoc", 10, "maxSoc", 90);
		this.assertLimitFaults("maxChargePower of limit0 is missing", "maxDischargePower of limit0 is missing");
		this.files.remove(LimitRules.BATTERY + ".limit0");

		this.add(LimitRules.SETPOINT, "limit1", "channel", "meter1/x", "lowerLimit", 5, "upperLimit", 4);
		this.add("Meter", "meter1");
		this.assertLimitFaults("upperLimit of limit1 is below lowerLimit");
		this.files.remove(LimitRules.SETPOINT + ".limit1");

		this.add(LimitRules.SWITCH, "limit2", "channel", "meter1/x", "secondsBetweenChanges", 0);
		this.add(LimitRules.TRIP, "limit3", "tripChannels", new String[] { "" });
		this.assertLimitFaults("secondsBetweenChanges of limit2 is not in the allowed range",
				"tripChannels of limit3 is missing");
	}

	@Test
	void aRemoteChangeCannotRemoveALimitThatIsNeeded() {
		this.add("Controller", "ctrl0", "ess.id", "meter0", "inputChannelAddress", "");
		this.addBatteryLimit("limit0", "meter0", 3000, 10, 90);
		final var after = new TreeMap<>(this.files);
		after.remove(LimitRules.BATTERY + ".limit0");
		final var refused = assertThrows(OpenemsException.class,
				() -> Validation.refuseNew(this.files, after, WITH_LIMITS, this.site));
		assertEquals("The configuration is not valid: hardware limit of meter0 is missing", refused.getMessage());
		assertDoesNotThrow(() -> Validation.refuseNew(after, this.files, WITH_LIMITS, this.site));
	}

	// ---- site and operating modes ----

	private static final ComponentTypes WITH_SITE = name -> switch (name) {
	case SiteRules.SITE -> type(false, Set.of(),
			setting("gridConnection", OpenemsType.STRING, "\"NOT_SET\"", "NOT_SET", "YES", "NO"),
			setting("gridMeter.id", OpenemsType.STRING, "\"\""), setting("minGridVoltage", OpenemsType.INTEGER, "180"),
			setting("generatorMeter.id", OpenemsType.STRING, "\"\""));
	case SiteRules.SELF_CONSUMPTION -> type(true, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("reserveSoc", OpenemsType.INTEGER, "-1"), setting("reserveDistance", OpenemsType.INTEGER, "3"));
	case SiteRules.GRID_LIMIT -> type(true, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("importLimit", OpenemsType.INTEGER, "-1"), setting("exportLimit", OpenemsType.INTEGER, "-1"),
			setting("warningDelay", OpenemsType.INTEGER, "60"), setting("manualMinPower", OpenemsType.INTEGER, "0"),
			setting("manualMaxPower", OpenemsType.INTEGER, "0"));
	case SiteRules.TIME_OF_USE -> type(true, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("periods", OpenemsType.STRING, "[]"), setting("targetDistance", OpenemsType.INTEGER, "3"),
			setting("maxClockError", OpenemsType.INTEGER, "60"));
	case SiteRules.BACKUP -> type(true, Set.of(), setting("ess.id", OpenemsType.STRING, "null"),
			setting("generatorMeter.id", OpenemsType.STRING, "\"\""),
			setting("pvInverter.id", OpenemsType.STRING, "\"\""), setting("startChannel", OpenemsType.STRING, "\"\""),
			setting("startCondition", OpenemsType.STRING, "\"STATE_OF_CHARGE\"", "STATE_OF_CHARGE", "OUTAGE"),
			setting("startSoc", OpenemsType.INTEGER, "-1"), setting("stopSoc", OpenemsType.INTEGER, "-1"),
			setting("minGeneratorPower", OpenemsType.INTEGER, "-1"),
			setting("maxGeneratorPower", OpenemsType.INTEGER, "-1"),
			setting("outageDelay", OpenemsType.INTEGER, "5"), setting("returnDelay", OpenemsType.INTEGER, "60"),
			setting("minGeneratorVoltage", OpenemsType.INTEGER, "180"),
			setting("startTimeout", OpenemsType.INTEGER, "60"), setting("startAttempts", OpenemsType.INTEGER, "3"),
			setting("startPause", OpenemsType.INTEGER, "30"));
	case "GridMeter" ->
		type(false, Set.of(), setting("type", OpenemsType.STRING, "\"GRID\"", "GRID", "GRID_GENSET", "PRODUCTION"));
	case "Generator" -> type(false, Set.of(), setting("type", OpenemsType.STRING, "\"GRID_GENSET\""));
	default -> TYPES.get(name);
	};

	private void site(Object... settings) {
		this.files.put(SiteRules.SITE, file(SiteRules.SITE, settings));
	}

	private void assertSiteFaults(String... expected) {
		assertEquals(List.of(expected),
				Validation.of(this.files, WITH_SITE, this.site).stream().map(Object::toString).sorted().toList());
	}

	@Test
	void theGridConnectionMustBeSet() {
		this.assertSiteFaults("gridConnection of _enerosSite is not set");
		this.site("id", "_enerosSite");
		this.assertSiteFaults("gridConnection of _enerosSite is not set");
		this.site("id", "_enerosSite", "gridConnection", "NOT_SET", "gridMeter.id", "meter0");
		this.assertSiteFaults("gridConnection of _enerosSite is not set");
		this.site("id", "_enerosSite", "gridConnection", "NO");
		this.assertSiteFaults();
	}

	@Test
	void aSiteWithAGridConnectionNeedsItsMeter() {
		this.add("GridMeter", "meter1", "type", "GRID");
		this.site("id", "_enerosSite", "gridConnection", "YES");
		this.assertSiteFaults("gridMeter.id of _enerosSite is missing");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter9");
		this.assertSiteFaults("gridMeter.id of _enerosSite names a component that does not exist");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1");
		this.assertSiteFaults();
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1", "minGridVoltage", -1);
		this.assertSiteFaults("minGridVoltage of _enerosSite is not in the allowed range");
	}

	@Test
	void theUtilityGridMeterIsNoGeneratorMeter() {
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1");
		this.add("GridMeter", "meter1", "TYPE", "GRID_GENSET");
		this.assertSiteFaults("gridMeter.id of _enerosSite names a generator meter");
		this.files.remove("GridMeter.meter1");
		this.add("Generator", "meter1"); // from the default of its type
		this.assertSiteFaults("gridMeter.id of _enerosSite names a generator meter");
	}

	@Test
	void selfConsumptionNeedsAReserve() {
		this.site("id", "_enerosSite", "gridConnection", "NO");
		this.add(SiteRules.SELF_CONSUMPTION, "ctrl0", "ess.id", "meter0");
		this.assertSiteFaults("reserveSoc of ctrl0 is not in the allowed range");
		this.add(SiteRules.SELF_CONSUMPTION, "ctrl0", "ess.id", "meter0", "reserveSoc", 20, "reserveDistance", 101);
		this.assertSiteFaults("reserveDistance of ctrl0 is not in the allowed range");
		this.add(SiteRules.SELF_CONSUMPTION, "ctrl0", "ess.id", "meter0", "reserveSoc", 0);
		this.assertSiteFaults();
	}

	@Test
	void gridLimitNeedsOneLimitThatMakesSense() {
		this.site("id", "_enerosSite", "gridConnection", "NO");
		this.add(SiteRules.GRID_LIMIT, "ctrl0", "ess.id", "meter0");
		this.assertSiteFaults("importLimit of ctrl0 is not set, and exportLimit is not set either");
		this.add(SiteRules.GRID_LIMIT, "ctrl0", "ess.id", "meter0", "exportLimit", 0);
		this.assertSiteFaults();
		this.add(SiteRules.GRID_LIMIT, "ctrl0", "ess.id", "meter0", "importLimit", 5000, "exportLimit", -1000);
		this.assertSiteFaults("exportLimit of ctrl0 is not in the allowed range");
		this.add(SiteRules.GRID_LIMIT, "ctrl0", "ess.id", "meter0", "importLimit", 5000, "warningDelay", -1);
		this.assertSiteFaults("warningDelay of ctrl0 is not in the allowed range");
		this.add(SiteRules.GRID_LIMIT, "ctrl0", "ess.id", "meter0", "importLimit", 5000, "manualMinPower", 1);
		this.assertSiteFaults("manualMinPower of ctrl0 is above manualMaxPower");
	}

	@Test
	void aScheduleMustBeValid() {
		final var hold = "MON-SUN 18:00-22:00 HOLD";
		this.site("id", "_enerosSite", "gridConnection", "NO");
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0");
		this.assertSiteFaults("periods of ctrl0 holds no period");
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0", "periods", new String[] { "" });
		this.assertSiteFaults("periods of ctrl0 holds no period");
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0", "periods", new String[] { hold, "nonsense" });
		this.assertSiteFaults("periods of ctrl0 holds a period that is not valid: number 2");
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0", "Periods", new String[] { hold, hold });
		this.assertSiteFaults("periods of ctrl0 holds periods that overlap: number 1 and 2");
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0", "periods", new String[] { hold });
		this.assertSiteFaults();
		this.add(SiteRules.TIME_OF_USE, "ctrl0", "ess.id", "meter0", "periods", new String[] { hold },
				"targetDistance", 101, "maxClockError", 0);
		this.assertSiteFaults("maxClockError of ctrl0 is not in the allowed range",
				"targetDistance of ctrl0 is not in the allowed range");
	}

	@Test
	void theGeneratorMeterOfTheSiteIsAGeneratorMeter() {
		this.add("GridMeter", "meter1", "type", "GRID");
		this.add("GridMeter", "meter2", "type", "GRID_GENSET");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1", "generatorMeter.id", "meter1");
		this.assertSiteFaults("generatorMeter.id of _enerosSite names no generator meter");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1", "generatorMeter.id", "meter9");
		this.assertSiteFaults("generatorMeter.id of _enerosSite names a component that does not exist");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1", "generatorMeter.id", "meter2");
		this.assertSiteFaults();
	}

	@Test
	void backupSettingsMustMakeSense() {
		this.site("id", "_enerosSite", "gridConnection", "NO");
		this.add("Generator", "meter2");
		this.add(SiteRules.BACKUP, "ctrl0", "ess.id", "meter0"); // without a generator
		this.assertSiteFaults();
		this.add(SiteRules.BACKUP, "ctrl0", "ess.id", "meter0", "startChannel", "meter0/ActivePower");
		this.assertSiteFaults("generatorMeter.id of ctrl0 is missing");
		this.add(SiteRules.BACKUP, "ctrl0", "ess.id", "meter0", "generatorMeter.id", "meter2");
		this.assertSiteFaults("maxGeneratorPower of ctrl0 is not above minGeneratorPower",
				"minGeneratorPower of ctrl0 is not set");
		this.add(SiteRules.BACKUP, "ctrl0", "ess.id", "meter0", "generatorMeter.id", "meter2", "minGeneratorPower", 1500,
				"maxGeneratorPower", 6000); // the transfer switch starts the generator
		this.assertSiteFaults();
		this.addBackup("startSoc", 60, "stopSoc", 60);
		this.assertSiteFaults("stopSoc of ctrl0 is not above startSoc, or above 100");
		this.addBackup("startCondition", "OUTAGE");
		this.assertSiteFaults();
		this.addBackup("startSoc", 30, "stopSoc", 60, "reserveSoc", 101, "startAttempts", 0, "manualMinPower", 1);
		this.assertSiteFaults("manualMinPower of ctrl0 is above manualMaxPower",
				"reserveSoc of ctrl0 is not in the allowed range", "startAttempts of ctrl0 is not in the allowed range");
		this.addBackup("startSoc", 30, "stopSoc", 60);
		this.assertSiteFaults();
	}

	private void addBackup(Object... settings) {
		final var all = new java.util.ArrayList<Object>(List.of("ess.id", "meter0", "generatorMeter.id", "meter2",
				"startChannel", "meter0/ActivePower", "minGeneratorPower", 1500, "maxGeneratorPower", 6000));
		all.addAll(List.of(settings));
		this.add(SiteRules.BACKUP, "ctrl0", all.toArray());
	}

	@Test
	void refusesARemoteChangeThatTakesTheMeterAway() {
		this.add("GridMeter", "meter1", "type", "GRID");
		this.site("id", "_enerosSite", "gridConnection", "YES", "gridMeter.id", "meter1");
		final var before = Map.copyOf(this.files);
		this.files.remove("GridMeter.meter1");
		assertThrows(OpenemsException.class, () -> Validation.refuseNew(before, this.files, WITH_SITE, this.site));
		this.site("id", "_enerosSite", "gridConnection", "NO", "gridMeter.id", "");
		assertDoesNotThrow(() -> Validation.refuseNew(before, this.files, WITH_SITE, this.site));
	}
}
