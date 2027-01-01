package io.eneros.edge.configstore;

import static io.eneros.edge.configstore.Files.file;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Dictionary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.openems.common.exceptions.OpenemsException;

class SnapshotTest {

	private static final String SECRET = "s3cretValue";

	private static final ComponentTypes TYPES = name -> switch (name) {
	case "Meter", "Ess", "Influx" -> new ComponentTypes.Type(Set.of("code"), true, Set.of(), Map.of());
	case "Controller.Fix", "Controller.Debug.Log", "Controller.Api.Backend" ->
		new ComponentTypes.Type(Set.of(), true, Set.of(ComponentTypes.Type.CONTROLLER), Map.of());
	case "Core.User" -> new ComponentTypes.Type(Set.of("adminpassword"), false, Set.of(), Map.of());
	default -> null;
	};

	private final Map<String, Dictionary<String, Object>> files = new TreeMap<>();

	private void add(String type, String id, Object... settings) {
		final var all = new Object[settings.length + 4];
		System.arraycopy(new Object[] { "id", id, "service.factoryPid", type }, 0, all, 0, 4);
		System.arraycopy(settings, 0, all, 4, settings.length);
		this.files.put(type + "." + id, file(type + "." + id, all));
	}

	private void addSite() {
		this.add("Meter", "meter0", "enabled", true, "password", SECRET, "port", 502, "limit", 7L, "factor", 1.5f);
		this.add("Ess", "ess0", "enabled", true, "meter.id", "meter0", "meter.target", "derived");
		this.add("Controller.Fix", "ctrl0", "enabled", true, "power", 100);
		this.add("Controller.Fix", "ctrl1", "enabled", false, "power", 200);
		this.add("Controller.Debug.Log", "log0", "enabled", true);
		this.add("Controller.Api.Backend", "backend0", "enabled", true, "apikey", "edgeIdentity1", "uri", "wss://old");
		this.files.put("Core.User", file("Core.User", "id", "_user", "adminPassword", "aGFzaGhhc2g=", "language", "EN"));
		this.files.put(BackendGuard.BOUND_PID, file(BackendGuard.BOUND_PID, "Handler.target", BackendGuard.TARGET));
	}

	private Snapshot export() throws Exception {
		return Snapshot.of("5-abc", this.files, TYPES);
	}

	/** Sends the snapshot through JSON, as a user would. */
	private Snapshot exported() throws Exception {
		return Snapshot.from(JsonParser.parseString(this.export().toJson().toString()).getAsJsonObject(), TYPES);
	}

	private Plan restore(Snapshot snapshot) throws OpenemsException {
		final var plan = Plan.restore(snapshot, this.files, TYPES);
		this.apply(plan);
		return plan;
	}

	private void apply(Plan plan) {
		for (var write : plan.writes()) {
			if (write.properties() == null) {
				this.files.remove(write.pid());
				continue;
			}
			final var pid = write.pid() != null ? write.pid() : write.type() + "." + write.properties().get("id");
			if (this.files.containsKey(pid) && this.files.get(pid).get("service.factoryPid") != null
					|| write.pid() == null) {
				write.properties().put("service.factoryPid", write.type());
			}
			write.properties().put("service.pid", pid);
			this.files.put(pid, write.properties());
		}
	}

	private Object get(String id, String setting) {
		return this.files.values().stream().filter(f -> id.equals(f.get("id"))).findFirst().orElseThrow().get(setting);
	}

	private static JsonArray secrets(String... componentSettingValue) {
		final var result = new JsonArray();
		for (var i = 0; i < componentSettingValue.length; i += 3) {
			final var secret = new JsonObject();
			secret.addProperty("component", componentSettingValue[i]);
			secret.addProperty("setting", componentSettingValue[i + 1]);
			secret.addProperty("value", componentSettingValue[i + 2]);
			result.add(secret);
		}
		return result;
	}

	private static String message(org.junit.jupiter.api.function.Executable run) {
		return assertThrows(Exception.class, run).getMessage();
	}

	// ---- export ----

	@Test
	void namesSecretsAndNeverHoldsThem() throws Exception {
		this.addSite();
		this.add("Influx", "influx0", "apiKey", "tok3nInAField", "url", "http://bob:pw4711x@db", "code", "marked12");
		final var json = this.export().toJson().toString();
		for (var secret : List.of(SECRET, "edgeIdentity1", "aGFzaGhhc2g=", "tok3nInAField", "pw4711x", "marked12")) {
			assertFalse(json.contains(secret), secret);
		}
		final var influx = this.export().components().stream().filter(c -> c.id().equals("influx0")).findFirst()
				.orElseThrow();
		assertEquals(Set.of("apiKey", "url", "code"), influx.secrets());
		assertTrue(json.contains("\"version\":\"5-abc\""));
		assertFalse(json.contains("derived"));
	}

	@Test
	void aSecretInAnotherSettingBlocksTheExport() {
		this.addSite();
		this.add("Influx", "influx0", "alias", "Meter with " + SECRET, "url", "http://bob:pw4711x@db", "note", "pw4711x");
		final var message = message(this::export);
		assertTrue(message.contains("alias of influx0") && message.contains("note of influx0"), message);
		assertFalse(message.contains(SECRET) || message.contains("pw4711x"), message);
	}

	@Test
	void anUnknownTypeBlocksTheExport() {
		this.add("Not.Installed", "x0", "word", "abc");
		assertTrue(message(this::export).contains("x0 (Not.Installed)"));
	}

	@Test
	void emptySecretsAndSwitchesAreNotNamed() throws Exception {
		this.add("Influx", "influx0", "apiKey", "", "password", new String[0], "usePassword", true);
		assertEquals(Set.of(), this.export().components().getFirst().secrets());
	}

	@Test
	void valuesKeepTheirType() throws Exception {
		for (var value : new Object[] { "a", true, 5, 5L, 1.5, 1.5f, (short) 3, (byte) 4, 'c', new String[] { "a", "" },
				new String[0], new int[] { 1, 2 }, new Long[] { 1L }, new boolean[] { true }, Double.NaN }) {
			final var type = Value.typeOf(value);
			final var read = Value.read(JsonParser.parseString(Value.toJson(value).toString()), type);
			assertEquals(value.getClass().getSimpleName().replace("Integer[]", "int[]"), read.getClass().getSimpleName());
			assertTrue(Arrays.deepEquals(new Object[] { value }, new Object[] { read }), value.toString());
		}
		assertInstanceOf(String[].class, Value.read(Value.toJson(List.of("a")), Value.typeOf(List.of("a"))));
	}

	// ---- reading ----

	@ParameterizedTest
	@ValueSource(strings = { "'settings':{'password':'xxx'}", "'settings':{'code':'x'}",
			"'settings':{'url':'http://a:b@c'}", "'settings':{'service.pid':'x'}", "'settings':{'_x':'x'}",
			"'settings':{'a':'x'},'secrets':['a']", "'settings':{'a':1.5}", "'type':'Unknown'", "'id':''",
			"'settings':{'a':{'b':1}}" })
	void refusesASnapshotThatCannotBeRight(String change) {
		final var component = JsonParser
				.parseString("{'id':'m0','type':'Meter','single':false,'settings':{},'valueTypes':{},'secrets':[]}")
				.getAsJsonObject();
		JsonParser.parseString("{" + change + "}").getAsJsonObject().entrySet()
				.forEach(e -> component.add(e.getKey(), e.getValue()));
		final var list = new JsonArray();
		list.add(component);
		final var json = new JsonObject();
		json.addProperty("format", 1);
		json.addProperty("version", "1-a");
		json.add("components", list);
		assertThrows(OpenemsException.class, () -> {
			try {
				Snapshot.from(json, TYPES);
			} catch (io.openems.common.exceptions.OpenemsError.OpenemsNamedException e) {
				throw e instanceof OpenemsException o ? o : new OpenemsException(e.getMessage());
			}
		});
	}

	@Test
	void refusesAnotherFormatAndAnEmptySnapshot() {
		assertThrows(Exception.class,
				() -> Snapshot.from(JsonParser.parseString("{\"format\":2}").getAsJsonObject(), TYPES));
		assertThrows(Exception.class, () -> Snapshot.from(
				JsonParser.parseString("{\"format\":1,\"version\":\"1\",\"components\":[]}").getAsJsonObject(), TYPES));
	}

	// ---- restore ----

	@Test
	void aRollbackKeepsSecretsAndHoldsControllers() throws Exception {
		this.addSite();
		final var snapshot = this.exported();
		this.add("Meter", "meter0", "enabled", true, "password", "newS3cret", "port", 999);
		this.add("Ess", "added", "enabled", true);
		this.files.remove("Controller.Fix.ctrl1");
		this.add("Controller.Api.Backend", "backend0", "enabled", true, "apikey", "newIdentity", "uri", "wss://new");
		final var plan = this.restore(snapshot);

		assertEquals("newS3cret", this.get("meter0", "password"));
		assertEquals(502, this.get("meter0", "port"));
		assertEquals(7L, this.get("meter0", "limit"));
		assertEquals(true, this.get("meter0", "enabled"));
		assertFalse(this.files.containsKey("Ess.added"));
		assertEquals("newIdentity", this.get("backend0", "apikey"));
		assertEquals("wss://new", this.get("backend0", "uri"));
		assertTrue(this.files.containsKey(BackendGuard.BOUND_PID));
		assertEquals(false, this.get("ctrl0", "enabled"));
		assertEquals(false, this.get("ctrl1", "enabled"));
		assertEquals(true, this.get("log0", "enabled"));
		assertTrue(plan.writes().stream().noneMatch(w -> w.type().equals("Core.User") || "Ess.ess0".equals(w.pid())),
				"unchanged components are left alone");
		assertEquals("Controller.Fix", plan.writes().getFirst().type());
		assertEquals("{\"snapshotVersion\":\"5-abc\",\"controllersOff\":[\"ctrl0\"],\"missingSecrets\":[]}",
				plan.pending().describe(plan.pending().open(this.files)).toString());

		final var release = Plan.release(plan.pending(), this.files);
		this.apply(release);
		assertEquals(true, this.get("ctrl0", "enabled"));
		assertEquals(false, this.get("ctrl1", "enabled"));
		assertTrue(release.pending().items().isEmpty());
		assertThrows(OpenemsException.class, () -> Plan.release(release.pending(), this.files));
	}

	@Test
	void aNewGatewayWaitsForItsSecrets() throws Exception {
		this.addSite();
		this.add("Controller.Fix", "ctrl0", "enabled", true, "power", 100, "token", SECRET);
		final var snapshot = this.exported();
		this.files.clear();
		this.add("Controller.Api.Backend", "ctrlBackend9", "enabled", true, "apikey", "newIdentity");
		final var restored = this.restore(snapshot).pending();

		assertFalse(this.files.containsKey("Controller.Api.Backend.backend0"));
		assertEquals(false, this.get("meter0", "enabled"));
		assertNull(this.get("meter0", "password"));
		assertFalse(this.files.containsKey("Core.User"), "it would run with the default passwords");
		assertEquals(3, restored.describe(restored.open(this.files)).getAsJsonArray("missingSecrets").size());
		assertEquals(Pending.from(restored.toJson()).toJson(), restored.toJson());

		// Released before its secret is there
		final var release = Plan.release(restored, this.files);
		assertTrue(release.writes().isEmpty());
		final var next = release.pending();

		for (var wrong : List.of(secrets("meter0", "password", "xxx"), secrets("meter0", "password", ""),
				secrets("meter0", "port", "1"), secrets("ess0", "password", "a"), secrets(),
				secrets("meter0", "password", "a", "meter0", "password", "b"))) {
			assertThrows(Exception.class, () -> Plan.enterSecrets(wrong, next, this.files));
		}
		final var plan = Plan.enterSecrets(
				secrets("meter0", "password", "p1", "_user", "adminPassword", "h", "ctrl0", "token", "t"), next, this.files);
		this.apply(plan);
		assertEquals("p1", this.get("meter0", "password"));
		assertEquals(true, this.get("meter0", "enabled"));
		assertEquals(true, this.get("ctrl0", "enabled"));
		assertEquals("h", this.files.get("Core.User").get("adminPassword"));
		assertEquals("EN", this.files.get("Core.User").get("language"));
		assertTrue(plan.pending().items().isEmpty());
	}

	@Test
	void aControllerWithItsSecretStillWaitsForTheRelease() throws Exception {
		this.add("Controller.Fix", "ctrl0", "enabled", true, "token", SECRET);
		final var snapshot = this.exported();
		this.files.clear();
		final var plan = Plan.enterSecrets(secrets("ctrl0", "token", "t"), this.restore(snapshot).pending(), this.files);
		this.apply(plan);
		assertEquals(false, this.get("ctrl0", "enabled"));
		this.apply(Plan.release(plan.pending(), this.files));
		assertEquals(true, this.get("ctrl0", "enabled"));
	}

	@Test
	void anOrdinaryChangeCanFinishARestore() throws Exception {
		this.add("Meter", "meter0", "enabled", true, "password", SECRET);
		this.add("Controller.Fix", "ctrl0", "enabled", true);
		final var snapshot = this.exported();
		this.files.clear();
		final var pending = this.restore(snapshot).pending();
		this.add("Meter", "meter0", "enabled", true);
		assertEquals(Set.of("password"), pending.missingFor("Meter.meter0", this.files.get("Meter.meter0")));
		this.add("Meter", "meter0", "enabled", true, "password", "p");
		assertEquals(Set.of(), pending.missingFor("Meter.meter0", this.files.get("Meter.meter0")));
		this.files.remove("Controller.Fix.ctrl0");
		assertTrue(pending.open(this.files).isEmpty());
	}

	@Test
	void anIdOfTheBackendConnectionCannotBeUsed() throws Exception {
		this.add("Meter", "x0", "enabled", true);
		final var snapshot = this.exported();
		this.files.clear();
		this.add("Controller.Api.Backend", "x0", "enabled", true);
		assertThrows(OpenemsException.class, () -> Plan.restore(snapshot, this.files, TYPES));
	}
}
