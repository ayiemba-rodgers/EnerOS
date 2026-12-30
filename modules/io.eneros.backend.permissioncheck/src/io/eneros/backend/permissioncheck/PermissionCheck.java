package io.eneros.backend.permissioncheck;

import java.util.concurrent.CompletableFuture;

import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.configdelivery.api.ConfigUpdates;
import io.eneros.backend.directory.api.Directory;
import io.openems.backend.common.jsonrpc.JsonRpcRequestHandler;
import io.openems.backend.common.metadata.User;
import io.openems.common.exceptions.OpenemsError;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.jsonrpc.base.GenericJsonrpcResponseSuccess;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcResponseSuccess;
import io.openems.common.jsonrpc.request.EdgeRpcRequest;
import io.openems.common.jsonrpc.response.EdgeRpcResponse;

/**
 * Decides on each UI request, and passes only allowed requests on to the OpenEMS
 * request handler. See the Security and Access Control Plan, section 8.4.
 *
 * <p>
 * It stops with the directory or the audit store. The UI connection is bound to this module, so it
 * then closes.
 */
@Component(//
		name = PermissionCheck.NAME, //
		immediate = true, //
		service = JsonRpcRequestHandler.class, //
		property = PermissionCheck.MARKER + "=true" //
)
public final class PermissionCheck implements JsonRpcRequestHandler {

	static final String NAME = "EnerOS.PermissionCheck";
	static final String MARKER = "eneros.permissioncheck";

	private final Logger log = LoggerFactory.getLogger(PermissionCheck.class);
	private final AuditLog audit;
	private final Directory directory;
	private final JsonRpcRequestHandler openems;
	private final BindingCheck bindingCheck;
	private final Runnable stopRefusals;

	/** Optional: without it, only configuration updates do not work. */
	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	volatile ConfigUpdates configUpdates;

	@Activate
	public PermissionCheck(BundleContext context, @Reference AuditLog audit, @Reference Directory directory,
			@Reference(target = "(!(" + MARKER + "=true))") JsonRpcRequestHandler openems,
			@Reference ServiceComponentRuntime runtime) {
		this(audit, directory, openems, new BindingCheck(context, runtime));
		this.log.info("The permission check is active");
	}

	PermissionCheck(AuditLog audit, Directory directory, JsonRpcRequestHandler openems, BindingCheck bindingCheck) {
		this.audit = audit;
		this.directory = directory;
		this.openems = openems;
		this.bindingCheck = bindingCheck;
		this.stopRefusals = directory.onRefusal(this::recordRefusal);
	}

	@Deactivate
	void deactivate() {
		this.stopRefusals.run();
		this.bindingCheck.close();
		this.log.info("The permission check is stopped");
	}

	@Override
	public CompletableFuture<? extends JsonrpcResponseSuccess> handleRequest(String context, User user,
			JsonrpcRequest request) throws OpenemsNamedException {
		if (DirectoryRequests.ADD_SITE.equals(request.getMethod())) {
			return this.addSite(user, request);
		}
		if (!EdgeRpcRequest.METHOD.equals(request.getMethod())) {
			// The UI does not use the other requests of the OpenEMS handler
			throw this.refuse(user, null, new Request(null, request.getMethod()), Policy.Decision.NO_RULE);
		}
		final var edgeRpc = EdgeRpcRequest.from(request);
		final var edgeId = edgeRpc.getEdgeId();
		final var asked = Request.from(edgeRpc.getPayload());
		final var decision = Policy.decide(this.directory.getRoles(user.getUserId(), edgeId), asked);
		if (decision != Policy.Decision.ALLOWED) {
			throw this.refuse(user, edgeId, asked, decision);
		}
		if (DirectoryRequests.contains(asked)) {
			final var payload = edgeRpc.getPayload();
			final var result = this.changeDirectory(user, edgeId, asked, () -> DirectoryRequests
					.handle(this.directory, user.getUserId(), edgeId, payload.getMethod(), payload.getParams()));
			return CompletableFuture.completedFuture(new EdgeRpcResponse(edgeRpc.getId(),
					new GenericJsonrpcResponseSuccess(payload.getId(), result)));
		}
		if (ConfigRequests.contains(asked)) {
			final var updates = this.configUpdates;
			if (updates == null) {
				throw OpenemsError.GENERIC.exception("Configuration updates are not available now");
			}
			// The module records each change itself
			final var payload = edgeRpc.getPayload();
			return CompletableFuture.completedFuture(new EdgeRpcResponse(edgeRpc.getId(),
					new GenericJsonrpcResponseSuccess(payload.getId(),
							ConfigRequests.handle(updates, user, edgeId, payload.getMethod(), payload.getParams()))));
		}
		if (Policy.isRead(asked)) {
			return this.openems.handleRequest(context, user, request);
		}
		return this.passChangeOn(context, user, request, edgeId, asked);
	}

	/** Records a change before it is passed on, and its outcome afterwards. */
	private CompletableFuture<? extends JsonrpcResponseSuccess> passChangeOn(String context, User user,
			JsonrpcRequest request, String edgeId, Request asked) throws OpenemsNamedException {
		this.audit.record(event(user, edgeId, asked, Result.STARTED, null));
		this.log.info("Allowed: user [{}] on [{}]: {}", user.getUserId(), edgeId, asked);
		try {
			return this.openems.handleRequest(context, user, request).whenComplete((_, error) -> this.audit
					.recordRepeated(event(user, edgeId, asked, error == null ? Result.SUCCEEDED : Result.FAILED, null)));
		} catch (OpenemsNamedException | RuntimeException e) {
			this.audit.recordRepeated(event(user, edgeId, asked, Result.FAILED, null));
			throw e;
		}
	}

	private interface DirectoryChange {
		JsonObject run() throws OpenemsNamedException;
	}

	/** The directory records each change itself, so only a failure is recorded here. */
	private JsonObject changeDirectory(User user, String edgeId, Request asked, DirectoryChange change)
			throws OpenemsNamedException {
		try {
			return change.run();
		} catch (OpenemsNamedException | RuntimeException e) {
			this.audit.recordRepeated(event(user, edgeId, asked, Result.FAILED, null));
			throw e;
		}
	}

	/** OpenEMS has refused these itself. For a request to a site, it does not tell what was inside. */
	private void recordRefusal(Directory.Refusal r) {
		this.audit.recordRepeated(new AuditEvent(Type.REQUEST, r.userId(),
				r.edgeId() == null ? null : Request.clean(r.edgeId()), null, Request.clean(r.request()), null,
				Result.REFUSED, (r.hasRole() ? Policy.Decision.ROLE_NOT_ALLOWED : Policy.Decision.NO_ROLE).name()));
	}

	private static AuditEvent event(User user, String edgeId, Request asked, Result result, String detail) {
		return new AuditEvent(Type.REQUEST, user.getUserId(), edgeId,
				asked.componentId() == null ? null : Request.clean(asked.componentId()), Request.clean(asked.method()),
				null, result, detail);
	}

	/** Roles are given per site, so a Platform Administrator of any site may add one. */
	private CompletableFuture<JsonrpcResponseSuccess> addSite(User user, JsonrpcRequest request)
			throws OpenemsNamedException {
		if (!this.directory.isPlatformAdministrator(user.getUserId())) {
			throw this.refuse(user, null, new Request(null, request.getMethod()), Policy.Decision.ROLE_NOT_ALLOWED);
		}
		return CompletableFuture.completedFuture(new GenericJsonrpcResponseSuccess(request.getId(),
				this.changeDirectory(user, null, new Request(null, request.getMethod()), () -> DirectoryRequests
						.addSite(this.directory, user.getUserId(), request.getParams()))));
	}

	private OpenemsNamedException refuse(User user, String edgeId, Request request, Policy.Decision decision) {
		final var site = edgeId == null ? null : Request.clean(edgeId);
		this.log.warn("Refused: user [{}] on [{}]: {} ({})", user.getUserId(), site, request, decision);
		this.audit.recordRepeated(event(user, site, request, Result.REFUSED, decision.name()));
		return OpenemsError.GENERIC.exception(switch (decision) {
		case NO_ROLE -> "You have no role on this site";
		case ROLE_NOT_ALLOWED -> "Your role does not allow this action";
		case NO_VERSION -> "A configuration change must name the version it is based on";
		case NO_RULE, ALLOWED -> "EnerOS does not offer the request [" + request + "]";
		});
	}
}
