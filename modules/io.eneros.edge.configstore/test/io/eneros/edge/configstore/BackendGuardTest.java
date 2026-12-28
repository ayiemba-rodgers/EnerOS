package io.eneros.edge.configstore;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.google.gson.JsonParser;

class BackendGuardTest {

	@ParameterizedTest
	@CsvSource(quoteCharacter = '`', nullValues = "null", value = {
			"updateComponentConfig,`{\"method\":\"updateComponentConfig\",\"params\":{}}`",
			"deleteComponentConfig,`{\"method\":\"authenticatedRpc\",\"params\":{\"payload\":{\"method\":\"deleteComponentConfig\",\"params\":{}}}}`",
			"addAppInstance,`{\"method\":\"authenticatedRpc\",\"params\":{\"payload\":{\"method\":\"componentJsonApi\",\"params\":{\"componentId\":\"_appManager\",\"payload\":{\"method\":\"addAppInstance\"}}}}}`",
			"null,`{\"method\":\"authenticatedRpc\",\"params\":{\"payload\":{\"method\":\"componentJsonApi\",\"params\":{\"payload\":{\"method\":\"enerosConfigUpdate\",\"params\":{\"operations\":[{\"method\":\"updateComponentConfig\"}]}}}}}}`",
			"null,`{\"method\":\"getEdgeConfig\",\"params\":{\"payload\":\"updateComponentConfig\"}}`",
			"null,`{\"params\":[]}`" })
	void findsAChangeWithoutAVersion(String method, String request) {
		assertEquals(method, BackendGuard.withoutVersion(JsonParser.parseString(request).getAsJsonObject()));
	}
}
