package io.eneros.backend.permissioncheck;

import java.util.concurrent.CompletableFuture;

import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.backend.directory.api.Directory;
import io.openems.backend.common.jsonrpc.JsonRpcRequestHandler;
import io.openems.backend.common.metadata.User;
import io.openems.common.exceptions.OpenemsError;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcResponseSuccess;
import io.openems.common.jsonrpc.request.EdgeRpcRequest;

/**
 * Decides on each UI request, and passes only allowed requests on to the OpenEMS
 * request handler. See the Security and Access Control Plan, section 8.4.
 *
 * <p>
 * It stops with the directory. The UI connection is bound to this module, so it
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
	private final Directory directory;
	private final JsonRpcRequestHandler openems;
	private final BindingCheck bindingCheck;

	@Activate
	public PermissionCheck(BundleContext context, @Reference Directory directory,
			@Reference(target = "(!(" + MARKER + "=true))") JsonRpcRequestHandler openems,
			@Reference ServiceComponentRuntime runtime) {
		this(directory, openems, new BindingCheck(context, runtime));
		this.log.info("The permission check is active");
	}

	PermissionCheck(Directory directory, JsonRpcRequestHandler openems, BindingCheck bindingCheck) {
		this.directory = directory;
		this.openems = openems;
		this.bindingCheck = bindingCheck;
	}

	@Deactivate
	void deactivate() {
		this.bindingCheck.close();
		this.log.info("The permission check is stopped");
	}

	@Override
	public CompletableFuture<? extends JsonrpcResponseSuccess> handleRequest(String context, User user,
			JsonrpcRequest request) throws OpenemsNamedException {
		if (!EdgeRpcRequest.METHOD.equals(request.getMethod())) {
			// The UI does not use the other requests of the OpenEMS handler
			throw this.refuse(user, "-", new Request(null, request.getMethod()), Policy.Decision.NO_RULE);
		}
		final var edgeRpc = EdgeRpcRequest.from(request);
		final var edgeId = edgeRpc.getEdgeId();
		final var asked = Request.from(edgeRpc.getPayload());
		final var decision = Policy.decide(this.directory.getRoles(user.getUserId(), edgeId), asked);
		if (decision != Policy.Decision.ALLOWED) {
			throw this.refuse(user, edgeId, asked, decision);
		}
		if (!Policy.isView(asked)) {
			this.log.info("Allowed: user [{}] on [{}]: {}", user.getUserId(), edgeId, asked);
		}
		return this.openems.handleRequest(context, user, request);
	}

	private OpenemsNamedException refuse(User user, String edgeId, Request request, Policy.Decision decision) {
		this.log.warn("Refused: user [{}] on [{}]: {} ({})", user.getUserId(), Request.clean(edgeId), request,
				decision);
		return OpenemsError.GENERIC.exception(switch (decision) {
		case NO_ROLE -> "You have no role on this site";
		case ROLE_NOT_ALLOWED -> "Your role on this site does not allow this action";
		case NO_VERSION -> "A configuration change must name the version it is based on";
		case NO_RULE, ALLOWED -> "EnerOS does not offer the request [" + request + "]";
		});
	}
}
