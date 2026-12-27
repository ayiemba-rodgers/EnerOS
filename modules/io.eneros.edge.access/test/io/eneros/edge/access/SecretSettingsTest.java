package io.eneros.edge.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Proxy;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.osgi.service.metatype.AttributeDefinition;
import org.osgi.service.metatype.MetaTypeInformation;
import org.osgi.service.metatype.MetaTypeService;
import org.osgi.service.metatype.ObjectClassDefinition;

class SecretSettingsTest {

	/** Makes an object that answers only the given methods. */
	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, Map<String, Object> answers) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(_, method, _) -> answers.get(method.getName()));
	}

	private static AttributeDefinition setting(String id, int type) {
		return fake(AttributeDefinition.class, Map.of("getID", id, "getType", type, "getName", "Name of " + id));
	}

	private static int typeOf(AttributeDefinition setting) {
		final var definition = fake(ObjectClassDefinition.class,
				Map.of("getAttributeDefinitions", new AttributeDefinition[] { setting }));
		final var information = fake(MetaTypeInformation.class, Map.of("getObjectClassDefinition", definition));
		final var result = new SecretSettings(
				fake(MetaTypeService.class, Map.of("getMetaTypeInformation", information)),
				(pid, id) -> pid.equals("Pid") && id.equals("url")) //
				.getMetaTypeInformation(null).getObjectClassDefinition("Pid", null)
				.getAttributeDefinitions(ObjectClassDefinition.ALL)[0];
		assertEquals(setting.getID(), result.getID());
		assertEquals(setting.getName(), result.getName());
		return result.getType();
	}

	@Test
	void secretsAreMarkedAsPasswords() {
		assertEquals(AttributeDefinition.PASSWORD, typeOf(setting("apiKey", AttributeDefinition.STRING)));
		assertEquals(AttributeDefinition.PASSWORD, typeOf(setting("url", AttributeDefinition.STRING)));
		assertEquals(AttributeDefinition.PASSWORD, typeOf(setting("salt", AttributeDefinition.PASSWORD)));
	}

	@Test
	void otherSettingsStayAsTheyAre() {
		assertEquals(AttributeDefinition.STRING, typeOf(setting("bucket", AttributeDefinition.STRING)));
		assertEquals(AttributeDefinition.BOOLEAN, typeOf(setting("usePassword", AttributeDefinition.BOOLEAN)));
	}

	@Test
	void aModuleWithoutSettings() {
		assertNull(new SecretSettings(fake(MetaTypeService.class, Map.of()), (_, _) -> false)
				.getMetaTypeInformation(null));
	}
}
