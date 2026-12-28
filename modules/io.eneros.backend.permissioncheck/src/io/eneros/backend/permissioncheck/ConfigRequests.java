package io.eneros.backend.permissioncheck;

import java.util.Map;

import com.google.gson.JsonObject;

import io.eneros.backend.configdelivery.api.ConfigUpdates;
import io.eneros.backend.configdelivery.api.ConfigUpdates.Action;
import io.openems.backend.common.metadata.User;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/**
 * The requests for configuration updates. Backend answers them itself, and sends
 * the updates to Edge in their order. The permission check decides before it
 * calls this class.
 */
final class ConfigRequests {

	static final String SUBMIT = "enerosSubmitConfigUpdate";
	static final String WITHDRAW = "enerosWithdrawConfigUpdate";
	static final String GET_UPDATES = "enerosGetConfigUpdates";
	static final String GET_CONFIGURATION = "enerosGetConfiguration";
	static final String EXPORT_SNAPSHOT = "enerosExportSnapshot";
	static final String RESTORE_SNAPSHOT = "enerosRestoreSnapshot";
	static final String MAKE_TEMPLATE = "enerosMakeTemplate";
	static final String LOAD_TEMPLATE = "enerosLoadTemplate";
	static final String ENTER_SECRETS = "enerosEnterSecrets";
	static final String RELEASE_CONTROLLERS = "enerosReleaseControllers";

	private interface Handler {
		JsonObject handle(ConfigUpdates updates, User user, String edgeId, JsonObject params)
				throws OpenemsNamedException;
	}

	private static final Map<String, Handler> HANDLERS = Map.of(//
			SUBMIT, (updates, user, edgeId, p) -> updates.submit(user.getUserId(), user.getName(), edgeId, p), //
			WITHDRAW, (updates, user, edgeId, p) -> updates.withdraw(user.getUserId(), edgeId, p), //
			GET_UPDATES, (updates, _, edgeId, p) -> updates.getUpdates(edgeId, p), //
			GET_CONFIGURATION, (updates, _, edgeId, p) -> updates.getConfiguration(edgeId, p), //
			EXPORT_SNAPSHOT,
			(updates, user, edgeId, _) -> updates.exportSnapshot(user.getUserId(), user.getName(), edgeId), //
			RESTORE_SNAPSHOT, submit(Action.RESTORE_SNAPSHOT), //
			MAKE_TEMPLATE,
			(updates, user, edgeId, p) -> updates.makeTemplate(user.getUserId(), user.getName(), edgeId, p), //
			LOAD_TEMPLATE, submit(Action.LOAD_TEMPLATE), //
			ENTER_SECRETS, submit(Action.ENTER_SECRETS), //
			RELEASE_CONTROLLERS, submit(Action.RELEASE_CONTROLLERS));

	private static Handler submit(Action action) {
		return (updates, user, edgeId, p) -> updates.submit(action, user.getUserId(), user.getName(), edgeId, p);
	}

	private ConfigRequests() {
	}

	/**
	 * Checks if a request to a site is one of these.
	 *
	 * @param request the {@link Request}
	 * @return true if so
	 */
	static boolean contains(Request request) {
		return request.componentId() == null && HANDLERS.containsKey(request.method());
	}

	static JsonObject handle(ConfigUpdates updates, User user, String edgeId, String method, JsonObject params)
			throws OpenemsNamedException {
		return HANDLERS.get(method).handle(updates, user, edgeId, params);
	}
}
