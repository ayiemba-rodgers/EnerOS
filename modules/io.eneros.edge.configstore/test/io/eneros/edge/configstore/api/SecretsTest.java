package io.eneros.edge.configstore.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SecretsTest {

	@ParameterizedTest
	@ValueSource(strings = { "apiKey", "password", "privateKeyPem", "accessToken", "clientSecret", "adminSalt" })
	void secretNames(String name) {
		assertTrue(Secrets.isSecretName(name));
	}

	@ParameterizedTest
	@ValueSource(strings = { "id", "alias", "url", "username", "bucket", "modbusUnitId", "keepAlive" })
	void otherNames(String name) {
		assertFalse(Secrets.isSecretName(name));
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://bob:pw@db:8086", "https://x.example/a?b=1&token=abc",
			"[{\"properties\":{\"API_KEY\":\"abc\"}}]", "{\"uri\":\"mqtt://a:b@c\"}", "{\"pin\":1234}" })
	void textWithASecret(String text) {
		assertTrue(Secrets.isInText(text));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "http://localhost:8086", "https://x.example/a?b=1", "[]", "{not json",
			"{\"password\":\"\"}", "bob@example.com", "[{\"appId\":\"App.Meter\"}]" })
	void textWithoutASecret(String text) {
		assertFalse(Secrets.isInText(text));
	}

	@Test
	void aSwitchWithASecretNameIsNoSecret() {
		assertFalse(Secrets.isInText("{\"usePassword\":true}"));
	}
}
