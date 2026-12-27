package io.eneros.backend.permissioncheck;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EnerosRole;
import io.openems.backend.common.metadata.User;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.jsonrpc.base.GenericJsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.request.ComponentJsonApiRequest;
import io.openems.common.jsonrpc.request.EdgeRpcRequest;
import io.openems.common.session.Language;
import io.openems.common.session.Role;

class PermissionCheckTest {

	private static final User USER = new User("user1", "user1", null, Language.EN, Role.GUEST, false,
			new JsonObject());

	/** What reached the OpenEMS handler. */
	private final List<JsonrpcRequest> passedOn = new ArrayList<>();

	/** The user is a Viewer on edge0 and a Commissioning Engineer on edge1. */
	private final PermissionCheck sut = new PermissionCheck(directory(), (_, _, request) -> {
		this.passedOn.add(request);
		return CompletableFuture.completedFuture(null);
	}, null);

	private static Directory directory() {
		final var roles = Map.of(//
				"user1/edge0", Set.of(EnerosRole.VIEWER), //
				"user1/edge1", Set.of(EnerosRole.COMMISSIONING_ENGINEER));
		return (Directory) Proxy.newProxyInstance(Directory.class.getClassLoader(), new Class<?>[] { Directory.class },
				(_, method, args) -> {
					assertEquals("getRoles", method.getName());
					return roles.getOrDefault(args[0] + "/" + args[1], Set.of());
				});
	}

	private static JsonrpcRequest request(String method) {
		return new GenericJsonrpcRequest(method, new JsonObject());
	}

	private String refusal(JsonrpcRequest request) {
		final var e = assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", USER, request));
		assertTrue(this.passedOn.isEmpty());
		return e.getMessage();
	}

	@Test
	void passesAnAllowedRequestOnUnchanged() throws OpenemsNamedException {
		final var view = new EdgeRpcRequest("edge0", request("getEdgeConfig"));
		final var restart = new EdgeRpcRequest("edge1",
				new ComponentJsonApiRequest("_host", request("executeSystemRestart")));
		this.sut.handleRequest("test", USER, view);
		this.sut.handleRequest("test", USER, restart);
		assertEquals(2, this.passedOn.size());
		assertSame(view, this.passedOn.get(0));
		assertSame(restart, this.passedOn.get(1));
	}

	@Test
	void usesTheRoleOfTheAskedSite() {
		assertTrue(this.refusal(new EdgeRpcRequest("edge0",
				new ComponentJsonApiRequest("_host", request("executeSystemRestart")))).contains("does not allow"));
		assertTrue(this.refusal(new EdgeRpcRequest("edge2", request("getEdgeConfig"))).contains("no role"));
	}

	@Test
	void refusesHiddenRequests() {
		final var command = new ComponentJsonApiRequest("_host", request("executeSystemCommand"));
		this.refusal(command);
		this.refusal(new EdgeRpcRequest("edge1", command));
		this.refusal(new EdgeRpcRequest("edge1", new EdgeRpcRequest("edge1", command)));
		this.refusal(new EdgeRpcRequest("edge1", new ComponentJsonApiRequest("_host", command)));
		this.refusal(new EdgeRpcRequest("edge1", new ComponentJsonApiRequest("_host", request("getEdgeConfig"))));
	}

	@Test
	void refusesOtherRequestsOfTheHandler() {
		for (var method : List.of("getEdgesStatus", "getEdgesChannelsValues", "setGridConnSchedule", "unknown")) {
			assertTrue(this.refusal(request(method)).contains("does not offer"));
		}
	}

	@Test
	void refusesUnreadableRequests() {
		this.refusal(request(EdgeRpcRequest.METHOD));
		this.refusal(new EdgeRpcRequest("edge1", request(ComponentJsonApiRequest.METHOD)));
	}

	@Test
	void cleansTextForTheLog() {
		assertEquals("a?b", Request.clean("a\nb"));
		assertEquals(100, Request.clean("x".repeat(5000)).length());
	}

	@Test
	void findsAMissingBinding() {
		final var name = "jsonRpcRequestHandler";
		assertTrue(BindingCheck.isBound(Map.of(name + ".target", "(eneros.permissioncheck=true)"), name));
		assertFalse(BindingCheck.isBound(Map.of(), name));
		assertFalse(BindingCheck.isBound(Map.of(name + ".target", "(eneros.permissioncheck=*)"), name));
		assertFalse(BindingCheck.isBound(Map.of(name + ".target", ""), name));
	}
}
