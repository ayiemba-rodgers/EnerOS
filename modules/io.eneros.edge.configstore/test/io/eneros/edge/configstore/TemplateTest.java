package io.eneros.edge.configstore;

import static io.eneros.edge.configstore.Files.file;
import static io.eneros.edge.configstore.ValidationTest.setting;
import static io.eneros.edge.configstore.ValidationTest.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.openems.common.types.OpenemsType;

class TemplateTest {

	private static final ComponentTypes TYPES = name -> switch (name) {
	case "Bridge" -> type(false, Set.of(), setting("ip", OpenemsType.STRING, "null"));
	case "Meter" -> type(false, Set.of("code"), setting("maxPower", OpenemsType.INTEGER, "9000"));
	case "Controller.Fix", "Controller.Api.Backend" -> type(true, Set.of());
	case "Core.AppManager" -> type(false, Set.of());
	case "Core.Meta" -> type(false, Set.of(), setting("timezone", OpenemsType.STRING, "\"\""));
	default -> null;
	};

	/** The site that the template is made from. */
	private final Map<String, Dictionary<String, Object>> source = new TreeMap<>();
	/** The site that it is loaded on. */
	private final Map<String, Dictionary<String, Object>> target = new TreeMap<>();

	private static void add(Map<String, Dictionary<String, Object>> files, String type, String id, Object... settings) {
		final var all = new Object[settings.length + 4];
		System.arraycopy(new Object[] { "id", id, "service.factoryPid", type }, 0, all, 0, 4);
		System.arraycopy(settings, 0, all, 4, settings.length);
		files.put(type + "." + id, file(type + "." + id, all));
	}

	private static void addGateway(Map<String, Dictionary<String, Object>> files, String name) {
		add(files, "Controller.Api.Backend", "backend0", "enabled", true, "apikey", "identityOf" + name, "uri", "wss://a");
		files.put(BackendGuard.BOUND_PID, file(BackendGuard.BOUND_PID, "Handler.target", BackendGuard.TARGET));
		files.put("Core.Host", file("Core.Host", "id", "_host", "networkConfiguration", "network of " + name));
		files.put("Core.SerialNumber",
				file("Core.SerialNumber", "id", "_serialNumber", "data", "{\"ess0\":{\"Serial\":\"device of " + name + "\"}}"));
		files.put("Core.User", file("Core.User", "id", "_user", "adminPassword", "hashOf" + name));
	}

	@BeforeEach
	void before() {
		addGateway(this.source, "SiteA");
		this.source.put("Core.Meta", file("Core.Meta", "id", "_meta", "timezone", "Europe/Berlin", "placeName", ""));
		this.source.put("Core.AppManager", file("Core.AppManager", "id", "_appManager", "apps", "[{\"x\":\"10.1.1.1\"}]"));
		add(this.source, "Bridge", "modbus0", "enabled", true, "ip", "10.0.0.5", "port", 502, "note", "see http://10.0.0.7");
		add(this.source, "Meter", "meter0", "enabled", true, "modbus.id", "modbus0", "code", "meterSecretA", "maxPower",
				12000L, "minPower", 100, "invert", false, "version", "1.2.3");
		add(this.source, "Meter", "meter1", "enabled", true, "maxPower", 9000);
		add(this.source, "Controller.Fix", "ctrl0", "enabled", true, "power", 500);

		addGateway(this.target, "SiteB");
		add(this.target, "Meter", "old0", "enabled", true);
	}

	private JsonObject make(String params) throws Exception {
		return JsonParser.parseString(Template.make(Snapshot.of("5-abc", this.source, TYPES), TYPES,
				JsonParser.parseString(params.replace('\'', '"')).getAsJsonObject()).toString()).getAsJsonObject();
	}

	private static Set<String> marked(JsonObject template) {
		final var result = new TreeSet<String>();
		for (var c : template.getAsJsonArray("components")) {
			c.getAsJsonObject().getAsJsonArray("siteValues")
					.forEach(n -> result.add(c.getAsJsonObject().get("id").getAsString() + "/" + n.getAsString()));
		}
		return result;
	}

	private static JsonArray values(String... componentSettingValue) {
		final var result = new JsonArray();
		for (var i = 0; i < componentSettingValue.length; i += 3) {
			final var value = new JsonObject();
			value.addProperty("component", componentSettingValue[i]);
			value.addProperty("setting", componentSettingValue[i + 1]);
			value.add("value", JsonParser.parseString(componentSettingValue[i + 2]));
			result.add(value);
		}
		return result;
	}

	private static JsonArray siteB() {
		return values("_meta", "timezone", "\"Africa/Nairobi\"", "_meta", "gridConnectionPointFuseLimit", "63", "modbus0",
				"ip", "\"10.9.9.9\"", "modbus0", "note", "\"none\"", "meter0", "maxPower", "7000", "meter0", "minPower",
				"50", "ctrl0", "power", "300");
	}

	private static String message(org.junit.jupiter.api.function.Executable run) {
		return assertThrows(Exception.class, run).getMessage();
	}

	@Test
	void marksWhatDiffersPerSite() throws Exception {
		assertEquals(new TreeSet<>(List.of("_meta/gridConnectionPointFuseLimit", "_meta/timezone", "ctrl0/power",
				"meter0/maxPower", "meter0/minPower", "modbus0/ip", "modbus0/note")), marked(this.make("{}")));
	}

	@Test
	void theSiteIdOfTheLogIsMarked() throws Exception {
		this.source.put("EnerOS.Log", file("EnerOS.Log", "siteId", "SiteA", "files", 10));
		assertTrue(marked(this.make("{}")).contains("EnerOS.Log/siteId"));
	}

	@Test
	void holdsNothingOfTheOtherSite() throws Exception {
		final var text = this.make("{}").toString();
		for (var value : List.of("10.0.0", "10.1.1", "12000", "Berlin", "meterSecretA", "SiteA", "wss://", "backend0",
				"_host", "_user", "_serialNumber")) {
			assertFalse(text.contains(value), value);
		}
		assertTrue(text.contains("\"secrets\":[\"code\"]"), text);
		assertTrue(text.contains("502"));
	}

	@Test
	void theEngineerCanChangeTheMarks() throws Exception {
		final var template = this.make("""
				{'mark':[{'component':'modbus0','setting':'port'}],
				'unmark':[{'component':'ctrl0','setting':'power'},{'component':'_meta','setting':'timezone'}]}""");
		assertTrue(marked(template).contains("modbus0/port"));
		assertFalse(marked(template).contains("ctrl0/power"));
		assertTrue(template.toString().contains("Europe/Berlin"));
		for (var wrong : List.of("'mark':[{'component':'modbus0','setting':'nothing'}]",
				"'mark':[{'component':'meter0','setting':'code'}]", "'mark':[{'component':'meter0','setting':'id'}]",
				"'mark':[{'component':'backend0','setting':'uri'}]",
				"'unmark':[{'component':'modbus0','setting':'port'}]")) {
			assertThrows(Exception.class, () -> this.make("{" + wrong + "}"), wrong);
		}
	}

	@Test
	void loadsOnAnotherSite() throws Exception {
		final var filled = Template.fill(this.make("{}"), siteB(), TYPES);
		final var plan = Plan.load(filled, this.target, TYPES);
		final var after = plan.after(this.target);

		assertEquals(Set.of("Controller.Api.Backend.backend0", BackendGuard.BOUND_PID, "Core.Host", "Core.User", "Core.SerialNumber", "Core.Meta",
				"Core.AppManager", "Bridge.modbus0", "Meter.meter0", "Meter.meter1", "Controller.Fix.ctrl0"), after.keySet());
		for (var pid : List.of("Controller.Api.Backend.backend0", BackendGuard.BOUND_PID, "Core.Host", "Core.User",
				"Core.SerialNumber")) {
			assertEquals(this.target.get(pid), after.get(pid), pid);
		}
		assertEquals("Africa/Nairobi", after.get("Core.Meta").get("timezone"));
		assertEquals("10.9.9.9", after.get("Bridge.modbus0").get("ip"));
		assertEquals(502, after.get("Bridge.modbus0").get("port"));
		assertEquals(7000L, after.get("Meter.meter0").get("maxPower"), "keeps the Java type");
		assertEquals(false, after.get("Meter.meter0").get("enabled"), "waits for its secret");
		assertEquals(true, after.get("Meter.meter1").get("enabled"));
		assertEquals(false, after.get("Controller.Fix.ctrl0").get("enabled"), "waits for its release");

		final var pending = plan.pending().toJson().toString();
		assertTrue(pending.contains("\"missing\":[\"code\"]") && pending.contains("\"isHeld\":true"), pending);
	}

	@Test
	void needsAValueForEachMarkedSetting() throws Exception {
		final var template = this.make("{}");
		final var some = siteB();
		some.remove(2);
		assertEquals("Enter the values of this site for: ip of modbus0", message(() -> Template.fill(template, some, TYPES)));

		for (var wrong : List.of("\"\"", "null", "\"xxx\"", "{\"a\":1}", "\"http://user:secret1@10.0.0.1\"")) {
			final var values = siteB();
			values.get(2).getAsJsonObject().add("value", JsonParser.parseString(wrong));
			final var message = message(() -> Template.fill(template, values, TYPES));
			assertTrue(message.contains("modbus0") && !message.contains("secret1"), wrong + ": " + message);
		}
		final var text = siteB();
		text.get(4).getAsJsonObject().addProperty("value", "much");
		assertEquals("The value for maxPower of meter0 does not have the right type",
				message(() -> Template.fill(template, text, TYPES)));

		final var more = siteB();
		more.addAll(values("modbus0", "port", "503"));
		assertTrue(message(() -> Template.fill(template, more, TYPES)).contains("does not ask for"));
		final var twice = siteB();
		twice.addAll(values("modbus0", "ip", "\"10.9.9.8\""));
		assertTrue(message(() -> Template.fill(template, twice, TYPES)).contains("twice"));
	}

	@Test
	void aTemplateIsNoSnapshot() throws Exception {
		final var template = this.make("{}");
		assertTrue(message(() -> Snapshot.from(template, TYPES)).contains("template"));
		final var snapshot = Snapshot.of("5-abc", this.source, TYPES).toJson();
		assertEquals("This is not a template", message(() -> Template.fill(snapshot, new JsonArray(), TYPES)));
	}

	@Test
	void refusesATemplateThatWouldChangeTheGateway() throws Exception {
		final var template = this.make("{}");
		final var host = template.getAsJsonArray("components").get(0).deepCopy().getAsJsonObject();
		host.addProperty("type", "Core.Host");
		host.addProperty("id", "_host");
		template.getAsJsonArray("components").add(host);
		assertTrue(message(() -> Template.fill(template, siteB(), TYPES)).contains("belongs to the gateway"));
	}
}
