package io.eneros.edge.access;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.google.gson.JsonParser;

class LoginGateTest {

	@ParameterizedTest
	@CsvSource(quoteCharacter = '`', value = { //
			"true,`{\"method\":\"executeSystemCommand\"}`", //
			"true,`{\"method\":\"edgeRpc\",\"params\":{\"payload\":{\"method\":\"componentJsonApi\",\"params\":{\"payload\":{\"method\":\"executeSystemCommand\"}}}}}`", //
			"true,`{\"method\":\"edgeRpc\",\"params\":[{\"method\":\"executeSystemCommand\"}]}`", //
			"false,`{\"method\":\"edgeRpc\",\"params\":{\"payload\":{\"method\":\"getEdgeConfig\"}}}`", //
			"false,`{\"method\":\"updateComponentConfig\",\"params\":{\"value\":\"executeSystemCommand\"}}`" })
	void aSystemCommandIsFoundOnAnyLevel(boolean expected, String request) {
		assertEquals(expected, LoginGate.hasSystemCommand(JsonParser.parseString(request)));
	}
}
