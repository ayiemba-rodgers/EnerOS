package io.eneros.edge.configstore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class UpdateRequestTest {

	private static final String UPDATE = "{'method':'updateComponentConfig','params':{'componentId':'ess0','properties':[{'name':'%s','value':%s}]}}";
	private static final String CREATE = "{'method':'createComponentConfig','params':{'factoryPid':'%s','properties':[{'name':'id','value':'%s'}]}}";
	private static final String DELETE = "{'method':'deleteComponentConfig','params':{'componentId':'%s'}}";

	private static JsonObject request(String id, String... operations) {
		return JsonParser.parseString(("{'updateId':'" + id + "','basedOn':'1-a','operations':["
				+ String.join(",", operations) + "]}").replace('\'', '"')).getAsJsonObject();
	}

	private static int steps(String... operations) throws Exception {
		return UpdateRequest.from(request("u-1", operations))
				.steps(new UpdateRequest.Existing(Set.of("ess0"), "Ess.X"::equals)).size();
	}

	@Test
	void validUpdate() throws Exception {
		assertEquals(4, steps(UPDATE.formatted("power", "5"), CREATE.formatted("Ess.X", "ess1"),
				DELETE.formatted("ess1"), CREATE.formatted("Ess.X", "ess1")));
	}

	@Test
	void changesThatCannotWork() {
		assertThrows(Exception.class, () -> steps());
		assertThrows(Exception.class, () -> steps(CREATE.formatted("Ess.Unknown", "ess1")));
		assertThrows(Exception.class, () -> steps(CREATE.formatted("Ess.X", "ess0")));
		assertThrows(Exception.class, () -> steps(CREATE.formatted("Ess.X", "")));
		assertThrows(Exception.class, () -> steps(DELETE.formatted("ess9")));
		assertThrows(Exception.class, () -> steps(DELETE.formatted("ess0"), UPDATE.formatted("power", "5")));
		assertThrows(Exception.class, () -> steps(UPDATE.formatted("id", "'ess7'")));
		assertThrows(Exception.class, () -> steps("{'method':'executeSystemCommand','params':{}}"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "'xxx'", "['a','xxx']", "{'key':'xxx'}", "'[{\\'key\\':\\'xxx\\'}]'" })
	void aHiddenValueIsRefused(String value) {
		assertThrows(Exception.class, () -> steps(UPDATE.formatted("password", value)));
	}

	@Test
	void theUpdateIdIsChecked() {
		assertThrows(Exception.class, () -> UpdateRequest.from(request("../u")));
		assertThrows(Exception.class, () -> UpdateRequest.from(request("")));
	}
}
