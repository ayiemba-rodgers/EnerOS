package io.eneros.backend.directory.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import io.openems.common.types.EdgeConfig;

class ConfigSecretsTest {

	private static JsonElement hide(String name, String json) {
		final var map = new TreeMap<String, JsonElement>();
		map.put(name, JsonParser.parseString(json));
		ConfigSecrets.hide(map);
		return map.get(name);
	}

	@Test
	void knowsTheNamesOfSecrets() {
		for (var name : List.of("password", "adminPassword", "apiKey", "apikey", "userkey", "identkey", "accessToken",
				"refreshToken", "securityToken", "privateKeyPem", "adminSalt", "remotePassword", "clientSecret",
				"API_KEY", "ACCESS_TOKEN", "pin", "keyForFreeApps")) {
			assertTrue(ConfigSecrets.isSecret(name), name);
		}
		for (var name : List.of("id", "alias", "enabled", "power", "ess.id", "ip", "port", "username", "mode",
				"keyStorePath", "controllers.ids", "timezone", "capacity", "minSoc", "author", "pinned")) {
			assertFalse(ConfigSecrets.isSecret(name), name);
		}
	}

	@Test
	void hidesSecretsEverywhere() {
		assertEquals("\"xxx\"", hide("apiKey", "\"admin:SECRET\"").toString());
		assertEquals("\"\"", hide("apiKey", "\"\"").toString());
		assertEquals("\"xxx\"", hide("pin", "1234").toString());
		assertEquals("[\"xxx\"]", hide("tokens", "[\"SECRET\"]").toString().replace("tokens", ""));
		assertEquals("{\"a\":{\"password\":\"xxx\",\"b\":1}}",
				hide("x", "{\"a\":{\"password\":\"SECRET\",\"b\":1}}").toString());
		assertEquals("[{\"appId\":\"App.A\",\"properties\":{\"ACCESS_TOKEN\":\"xxx\",\"N\":3}}]", hide("apps",
				"\"[{\\\"appId\\\":\\\"App.A\\\",\\\"properties\\\":{\\\"ACCESS_TOKEN\\\":\\\"SECRET\\\",\\\"N\\\":3}}]\"")
				.getAsString());
		assertEquals("mqtt://xxx@host:1883/a", hide("uri", "\"mqtt://user:SECRET@host:1883/a\"").getAsString());
		assertEquals("https://h/a?x=1&token=xxx&y=2", hide("url", "\"https://h/a?x=1&token=SECRET&y=2\"").getAsString());
	}

	@Test
	void keepsEverythingElse() {
		for (var json : List.of("5000", "true", "null", "\"MANUAL_ON\"", "\"http://192.168.0.1:80/a@b\"", "\"[not json\"",
				"\"a@b.org\"", "[\"ctrl0\",\"ctrl1\"]")) {
			assertEquals(JsonParser.parseString(json), hide("x", json));
		}
	}

	@Test
	void findsASettingThatHoldsASecret() {
		for (var json : List.of("{\"a\":[{\"password\":\"s\"}]}", "\"mqtt://user:s@host\"",
				"\"[ {\\\"ACCESS_TOKEN\\\" : \\\"s\\\"} ]\"")) {
			assertTrue(ConfigSecrets.holdsSecret("x", JsonParser.parseString(json)), json);
		}
		assertTrue(ConfigSecrets.holdsSecret("apiKey", JsonParser.parseString("\"s\"")));
		for (var json : List.of("5000", "null", "\"\"", "\"[ {\\\"a\\\" : 1} ]\"", "\"http://192.168.0.1/a\"", "[\"a\"]")) {
			assertFalse(ConfigSecrets.holdsSecret("x", JsonParser.parseString(json)), json);
		}
	}

	private static EdgeConfig config() {
		return EdgeConfig.fromJson(JsonParser.parseString("""
				{"components":{"influx0":{"alias":"","factoryId":"Timedata.InfluxDB",
				"properties":{"apiKey":"SECRET","org":"-"},"channels":{}}},"factories":{}}""").getAsJsonObject());
	}

	private static void assertHidden(EdgeConfig config) {
		assertFalse(config.toJson().toString().contains("SECRET"));
		final var properties = config.getComponent("influx0").get().getProperties();
		assertEquals("xxx", properties.get("apiKey").getAsString());
		assertEquals("-", properties.get("org").getAsString());
	}

	@Test
	void changesTheReceivedJsonAndTheParsedCopy() {
		final var received = config();
		ConfigSecrets.hide(received);
		assertHidden(received);

		final var parsed = config();
		parsed.getComponents();
		ConfigSecrets.hide(parsed);
		assertHidden(parsed);
	}

	@Test
	void acceptsAConfigurationWithoutComponents() {
		ConfigSecrets.hide(EdgeConfig.fromJson(JsonParser.parseString("{\"factories\":{}}").getAsJsonObject()));
		ConfigSecrets.hide(EdgeConfig.empty());
	}
}
