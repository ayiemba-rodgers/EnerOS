package io.eneros.backend.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

import io.eneros.backend.audit.KeycloakEvents.Position;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;

class KeycloakEventsTest {

	private static final long T = 1_798_000_000_000L;

	/** Events in the test server. */
	private final List<JsonObject> stored = new ArrayList<>();
	private int status = 200;
	private HttpServer server;
	private KeycloakEvents sut;

	@BeforeEach
	void setUp() throws Exception {
		this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		this.server.createContext("/", exchange -> {
			final var query = exchange.getRequestURI().getQuery();
			final String answer;
			if (query == null) {
				answer = "{\"access_token\":\"t\",\"expires_in\":300}";
			} else {
				final var from = Long.parseLong(query.replaceAll(".*dateFrom=(\\d+).*", "$1"));
				final var first = Integer.parseInt(query.replaceAll(".*first=(\\d+).*", "$1"));
				final var max = Integer.parseInt(query.replaceAll(".*max=(\\d+).*", "$1"));
				final var array = new JsonArray();
				this.stored.stream().filter(e -> e.get("time").getAsLong() >= from)
						.sorted(java.util.Comparator.comparing(e -> e.get("time").getAsLong())).skip(first).limit(max)
						.forEach(array::add);
				answer = array.toString();
			}
			final var bytes = answer.getBytes();
			exchange.sendResponseHeaders(this.status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		this.server.start();
		this.sut = new KeycloakEvents("http://localhost:" + this.server.getAddress().getPort() + "/", "r", "c", "s&=");
	}

	@AfterEach
	void tearDown() {
		this.sut.close();
		this.server.stop(0);
	}

	private static JsonObject event(String id, long time, String type, String user, String error) {
		final var o = JsonParser.parseString("{\"details\":{\"username\":\"SECRET\"},\"ipAddress\":\"1.2.3.4\"}")
				.getAsJsonObject();
		o.addProperty("id", id);
		o.addProperty("time", time);
		o.addProperty("type", type);
		if (user != null) {
			o.addProperty("userId", user);
		}
		if (error != null) {
			o.addProperty("error", error);
		}
		return o;
	}

	@Test
	void convertsLoginsWithoutTheTypedName() {
		final var found = KeycloakEvents.convertUserEvents(List.of(//
				event("1", T, "LOGIN_ERROR", null, "user_not_found"), //
				event("2", T + 1, "LOGIN", "u1", null), //
				event("3", T + 2, "LOGIN_ERROR", null, "user_not_found"), //
				event("4", T + 3, "LOGIN_ERROR", "u1", "invalid_user_credentials"), //
				event("5", T + 4, "UPDATE_CREDENTIAL", "u1", null)));
		assertEquals(4, found.size());
		final var unknown = found.getFirst();
		assertEquals("unknown user", unknown.event().actor());
		assertEquals(Result.REFUSED, unknown.event().result());
		assertEquals("LOGIN", unknown.event().operation());
		assertEquals(2, unknown.count());
		assertEquals(Result.SUCCEEDED, found.get(1).event().result());
		assertEquals("invalid_user_credentials", found.get(2).event().detail());
		assertEquals(Type.ACCOUNT, found.get(3).event().type());
		assertFalse(found.toString().contains("SECRET"));
	}

	@Test
	void convertsChangesOfAnAdministrator() {
		final var o = event("1", T, "", null, null);
		o.addProperty("operationType", "ACTION");
		o.addProperty("resourceType", "USER");
		o.addProperty("resourcePath", "users/u1/reset-password");
		o.add("authDetails", JsonParser.parseString("{\"userId\":\"admin\"}"));
		final var event = KeycloakEvents.convertAdminEvents(List.of(o)).getFirst().event();
		assertEquals("admin", event.actor());
		assertEquals("ACTION_USER", event.operation());
		assertEquals("users/u1/reset-password", event.subject());
	}

	@Test
	void readsEachEventOnce() throws Exception {
		IntStream.range(0, 1234).forEach(i -> this.stored.add(event("a" + i, T + i / 3, "LOGIN", "u", null)));
		var position = new Position();
		assertEquals(1234, this.sut.readUserEvents(position).size());
		assertTrue(this.sut.readUserEvents(position).isEmpty());
		// After a restart, with a new event and one that was stored late
		position = Position.from(JsonParser.parseString(position.toJson().toString()));
		this.stored.add(event("new", T + 500_000, "LOGIN", "u", null));
		this.stored.add(event("late", T + 400, "LOGIN", "u", null));
		assertEquals(2, this.sut.readUserEvents(position).size());
		assertTrue(this.sut.readUserEvents(position).isEmpty());
		assertEquals(1, position.toJson().getAsJsonObject("recent").size());
	}

	@Test
	void reportsAnErrorWithoutTheAnswer() {
		this.status = 401;
		final var e = assertThrows(IOException.class, () -> this.sut.readUserEvents(new Position()));
		assertEquals("Keycloak answers with status 401", e.getMessage());
	}
}
