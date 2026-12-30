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
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.configdelivery.api.ConfigUpdates;
import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EnerosRole;
import io.openems.backend.common.metadata.User;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.base.GenericJsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcResponseSuccess;
import io.openems.common.jsonrpc.request.ComponentJsonApiRequest;
import io.openems.common.jsonrpc.request.EdgeRpcRequest;
import io.openems.common.session.Language;
import io.openems.common.session.Role;

class PermissionCheckTest {

	private static final User USER = new User("user1", "user1", null, Language.EN, Role.GUEST, false,
			new JsonObject());

	/** What reached the OpenEMS handler. */
	private final List<JsonrpcRequest> passedOn = new ArrayList<>();

	private final List<String> audit = new ArrayList<>();
	private boolean auditFails;
	private CompletableFuture<JsonrpcResponseSuccess> answer = CompletableFuture.completedFuture(null);

	/** What was changed in the directory. */
	private final List<String> changes = new ArrayList<>();

	/** Stands for a request that OpenEMS refuses itself. */
	private Consumer<Directory.Refusal> refusals;

	/** The user is a Viewer on edge0 and a Commissioning Engineer on edge1. */
	private final PermissionCheck sut = new PermissionCheck(new AuditLog() {
		@Override
		public void record(AuditEvent event) throws OpenemsException {
			if (PermissionCheckTest.this.auditFails) {
				throw new OpenemsException("no disk");
			}
			this.recordRepeated(event);
		}

		@Override
		public void recordRepeated(AuditEvent e) {
			PermissionCheckTest.this.audit.add(e.actor() + " " + e.edgeId() + " " + e.component() + " " + e.operation()
					+ " " + e.result() + " " + e.detail());
		}
	}, this.directory(), (_, _, request) -> {
		this.passedOn.add(request);
		return this.answer;
	}, null);

	private Directory directory() {
		final var roles = Map.of(//
				"user1/edge0", Set.of(EnerosRole.VIEWER), //
				"user1/edge1", Set.of(EnerosRole.COMMISSIONING_ENGINEER), //
				"admin/edge1", Set.of(EnerosRole.PLATFORM_ADMINISTRATOR));
		return (Directory) Proxy.newProxyInstance(Directory.class.getClassLoader(), new Class<?>[] { Directory.class },
				(_, method, args) -> switch (method.getName()) {
				case "getRoles" -> roles.getOrDefault(args[0] + "/" + args[1], Set.of());
				case "isPlatformAdministrator" -> "admin".equals(args[0]);
				case "onRefusal" -> {
					this.refusals = refusalCallback(args[0]);
					yield (Runnable) () -> this.refusals = null;
				}
				default -> {
					this.changes.add(method.getName() + java.util.Arrays.toString(args));
					yield method.getName().equals("issueKey") ? "secret-key" : null;
				}
				});
	}

	@SuppressWarnings("unchecked")
	private static Consumer<Directory.Refusal> refusalCallback(Object callback) {
		return (Consumer<Directory.Refusal>) callback;
	}

	@Test
	void recordsWhatOpenemsRefuses() {
		this.refusals.accept(new Directory.Refusal("user1", "edge2", "edgeRpc", false));
		this.refusals.accept(new Directory.Refusal("user1", "edge0", "subscribeSystemLog", true));
		this.refusals.accept(new Directory.Refusal("user1", "a\nb".repeat(100), "getEdge", false));
		this.refusals.accept(new Directory.Refusal("user1", null, "addEdgeToUser", false));
		assertEquals("user1 edge2 null edgeRpc REFUSED NO_ROLE", this.audit.get(0));
		assertEquals("user1 edge0 null subscribeSystemLog REFUSED ROLE_NOT_ALLOWED", this.audit.get(1));
		assertFalse(this.audit.get(2).contains("\n"));
		assertTrue(this.audit.get(2).length() < 200);
		assertEquals("user1 null null addEdgeToUser REFUSED NO_ROLE", this.audit.get(3));
	}

	private String refusal(JsonrpcRequest request) {
		final var e = assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", USER, request));
		assertTrue(this.passedOn.isEmpty());
		assertTrue(this.changes.isEmpty());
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

	private static final User ADMIN = new User("admin", "admin", null, Language.EN, Role.GUEST, false,
			new JsonObject());

	private static JsonrpcRequest request(String method, String... params) {
		final var p = new JsonObject();
		for (var i = 0; i < params.length; i += 2) {
			p.addProperty(params[i], params[i + 1]);
		}
		return new GenericJsonrpcRequest(method, p);
	}

	@Test
	void managesTheDirectoryAsTheLoggedInUser() throws Exception {
		final var site = request("enerosAddSite", "siteId", "s9", "edgeId", "edge9", "name", "Nine", "actor", "x");
		this.sut.handleRequest("test", ADMIN, site);
		for (var r : List.of(request("enerosAddRole", "userId", "u", "role", "VIEWER", "actor", "x"),
				request("enerosRemoveRole", "userId", "u", "role", "VIEWER"), request("enerosRevokeEdgeKey"))) {
			this.sut.handleRequest("test", ADMIN, new EdgeRpcRequest("edge1", r));
		}
		final var issue = new EdgeRpcRequest("edge1", request("enerosIssueEdgeKey"));
		final var response = this.sut.handleRequest("test", ADMIN, issue).get();
		assertEquals(issue.getId(), response.getId());
		assertTrue(response.toString().contains("secret-key"));
		assertEquals(List.of("addSite[admin, Site[siteId=s9, edgeId=edge9, name=Nine], admin]",
				"addRole[admin, u, edge1, VIEWER]", "removeRole[admin, u, edge1, VIEWER]", "revokeKey[admin, edge1]",
				"issueKey[admin, edge1]"), this.changes);
		assertTrue(this.passedOn.isEmpty());
	}

	@Test
	void refusesToManageTheDirectoryWithoutTheRole() {
		this.refusal(request("enerosAddSite", "siteId", "s9", "edgeId", "edge9", "name", "Nine"));
		for (var method : List.of("enerosGetAccess", "enerosAddRole", "enerosIssueEdgeKey")) {
			for (var edgeId : List.of("edge0", "edge1", "edge2")) {
				this.refusal(new EdgeRpcRequest(edgeId, request(method, "userId", "user1", "role", "OPERATOR")));
			}
		}
		// Not on a site where the administrator has no role
		assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", ADMIN,
				new EdgeRpcRequest("edge0", request("enerosIssueEdgeKey"))));
		// Not hidden in another request
		assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", ADMIN,
				new EdgeRpcRequest("edge1", new ComponentJsonApiRequest("_host", request("enerosIssueEdgeKey")))));
		assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", ADMIN,
				new EdgeRpcRequest("edge1", request("enerosAddRole", "userId", "u", "role", "ROOT"))));
		assertTrue(this.changes.isEmpty());
		assertTrue(this.passedOn.isEmpty());
	}

	private static EdgeRpcRequest restart() {
		return new EdgeRpcRequest("edge1", new ComponentJsonApiRequest("_host", request("executeSystemRestart")));
	}

	@Test
	void recordsAChangeAndItsOutcome() throws Exception {
		this.answer = new CompletableFuture<>();
		this.sut.handleRequest("test", USER, restart());
		assertEquals(List.of("user1 edge1 _host executeSystemRestart STARTED null"), this.audit);
		this.answer.completeExceptionally(new OpenemsException("password=SECRET"));
		assertEquals("user1 edge1 _host executeSystemRestart FAILED null", this.audit.getLast());
		this.answer = CompletableFuture.completedFuture(null);
		this.sut.handleRequest("test", USER, restart());
		assertEquals("user1 edge1 _host executeSystemRestart SUCCEEDED null", this.audit.getLast());
		assertEquals(4, this.audit.size());
	}

	@Test
	void refusesAChangeThatCannotBeRecorded() throws Exception {
		this.auditFails = true;
		assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", USER, restart()));
		assertTrue(this.passedOn.isEmpty());
		// Reading still works, and is not recorded
		this.sut.handleRequest("test", USER, new EdgeRpcRequest("edge0", request("getEdgeConfig")));
		assertEquals(1, this.passedOn.size());
		assertTrue(this.audit.isEmpty());
	}

	@Test
	void passesConfigurationUpdatesToTheirModule() throws Exception {
		final var submit = new EdgeRpcRequest("edge1", request("enerosSubmitConfigUpdate", "author", "x"));
		assertThrows(OpenemsNamedException.class, () -> this.sut.handleRequest("test", USER, submit)); // no module
		final var calls = new ArrayList<String>();
		this.sut.configUpdates = (ConfigUpdates) Proxy.newProxyInstance(ConfigUpdates.class.getClassLoader(),
				new Class<?>[] { ConfigUpdates.class }, (_, method, args) -> {
					calls.add(method.getName() + java.util.Arrays.toString(args));
					return new JsonObject();
				});
		this.sut.handleRequest("test", USER, submit);
		this.sut.handleRequest("test", USER, new EdgeRpcRequest("edge1", request("enerosGetConfiguration")));
		assertEquals(List.of("submit[user1, user1, edge1, {\"author\":\"x\"}]", "getConfiguration[edge1, {}]"), calls);
		this.refusal(new EdgeRpcRequest("edge0", request("enerosSubmitConfigUpdate")));
		assertEquals(2, calls.size());
	}

	@Test
	void recordsRefusedRequests() {
		this.refusal(new EdgeRpcRequest("edge0", new ComponentJsonApiRequest("_host", request("executeSystemRestart"))));
		this.refusal(new EdgeRpcRequest("ed\nge", request("getEdgeConfig")));
		this.refusal(request("enerosAddSite"));
		assertEquals(List.of("user1 edge0 _host executeSystemRestart REFUSED ROLE_NOT_ALLOWED",
				"user1 ed?ge null getEdgeConfig REFUSED NO_ROLE", "user1 null null enerosAddSite REFUSED ROLE_NOT_ALLOWED"),
				this.audit);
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
		assertTrue(BindingCheck.isBound(Map.of(name + ".target", "(eneros.permissioncheck=true)"), name, BindingCheck.TARGET));
		assertFalse(BindingCheck.isBound(Map.of(), name, BindingCheck.TARGET));
		assertFalse(BindingCheck.isBound(Map.of(name + ".target", "(eneros.permissioncheck=*)"), name, BindingCheck.TARGET));
		assertFalse(BindingCheck.isBound(Map.of(name + ".target", ""), name, BindingCheck.TARGET));
	}
}
