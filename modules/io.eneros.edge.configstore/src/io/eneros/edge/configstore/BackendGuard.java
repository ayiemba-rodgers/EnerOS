package io.eneros.edge.configstore;

import java.util.Set;

import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

import io.openems.common.jsonrpc.base.JsonrpcResponseError;
import io.openems.edge.common.jsonapi.JsonApi;
import io.openems.edge.common.jsonapi.JsonApiBuilder;
import io.openems.edge.common.jsonapi.JsonApiEndpoint;
import io.openems.edge.common.jsonapi.MultipleJsonApiBinder;

/**
 * Stands between the connection to Backend and the OpenEMS request handlers. It
 * refuses each remote configuration change that names no version, and marks
 * everything else that Backend asks for as remote.
 *
 * <p>
 * It is used only if the setting {@link #BINDING} of {@link #BOUND_PID} is
 * {@link #TARGET}. {@link ConfigVersions} checks this.
 */
@Component(service = JsonApi.class, immediate = true, property = "eneros.versionguard=true")
public class BackendGuard implements JsonApi {

	static final String BOUND_PID = "io.openems.edge.controller.api.backend.handler.RootRequestHandler";
	static final String BINDING = "Handler.target";
	static final String TARGET = "(eneros.versionguard=true)";

	/**
	 * Refused before they start, because Felix cannot undo a refused delete. The
	 * store refuses any other remote change that names no version.
	 */
	private static final Set<String> WITHOUT_VERSION = Set.of(//
			"createComponentConfig", "updateComponentConfig", "deleteComponentConfig", //
			"addAppInstance", "updateAppInstance", "deleteAppInstance", "updateAppConfig", //
			"addTask", "updateTask", "deleteTask", "switchEvcsEvse");

	private final Logger log = LoggerFactory.getLogger(BackendGuard.class);
	private final MultipleJsonApiBinder openems = new MultipleJsonApiBinder();

	@Reference(//
			target = "(entry=edge.backend.root)", //
			policyOption = ReferencePolicyOption.GREEDY, //
			policy = ReferencePolicy.DYNAMIC, //
			cardinality = ReferenceCardinality.MULTIPLE //
	)
	protected void bindHandler(JsonApi handler) {
		this.openems.bindJsonApi(handler);
	}

	protected void unbindHandler(JsonApi handler) {
		this.openems.unbindJsonApi(handler);
	}

	@Override
	public void buildJsonApiRoutes(JsonApiBuilder builder) {
		final var original = this.openems.getJsonApiBuilder();
		original.addEndpointAddedListener(e -> this.add(builder, e));
		original.addEndpointRemovedListener(e -> builder.removeEndpoint(e.getMethod()));
		original.getEndpoints().values().forEach(e -> this.add(builder, e));
	}

	private void add(JsonApiBuilder builder, JsonApiEndpoint endpoint) {
		builder.addBuilder(new JsonApiBuilder().delegate(endpoint.getMethod(), (b, call) -> {
			final var refused = withoutVersion(call.getRequest().toJsonObject());
			if (refused != null) {
				this.log.warn("Refused the remote request {}, because it names no version", refused);
				call.setResponse(new JsonrpcResponseError(call.getRequest().getId(),
						"EnerOS: a remote configuration change must name the version it is based on"));
				return;
			}
			Origin.REMOTE.set(true);
			try {
				endpoint.handle(b, call);
			} finally {
				Origin.REMOTE.remove();
			}
		}, endpoint.getSubroutes()));
	}

	/**
	 * Looks for a configuration change in a request and in the requests inside it.
	 *
	 * @param request the request
	 * @return the method that changes the configuration, or null
	 */
	static String withoutVersion(JsonObject request) {
		if (request.has("method") && request.get("method").isJsonPrimitive()
				&& WITHOUT_VERSION.contains(request.get("method").getAsString())) {
			return request.get("method").getAsString();
		}
		return request.get("params") instanceof JsonObject params && params.get("payload") instanceof JsonObject inner
				? withoutVersion(inner)
				: null;
	}
}
