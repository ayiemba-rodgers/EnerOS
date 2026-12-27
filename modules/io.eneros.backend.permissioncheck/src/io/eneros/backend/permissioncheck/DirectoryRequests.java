package io.eneros.backend.permissioncheck;

import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EnerosRole;
import io.eneros.backend.directory.api.Site;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * The requests that manage sites, roles, and Edge identity keys. Backend answers
 * them itself, and never sends them to an Edge. The permission check decides
 * before it calls this class.
 */
final class DirectoryRequests {

	/** The only request that has no site yet. */
	static final String ADD_SITE = "enerosAddSite";

	static final String GET_ACCESS = "enerosGetAccess";
	static final String ADD_ROLE = "enerosAddRole";
	static final String REMOVE_ROLE = "enerosRemoveRole";
	static final String ISSUE_KEY = "enerosIssueEdgeKey";
	static final String REVOKE_KEY = "enerosRevokeEdgeKey";

	private interface Handler {
		JsonObject handle(Directory directory, String actor, String edgeId, JsonObject params)
				throws OpenemsNamedException;
	}

	private static final Map<String, Handler> HANDLERS = Map.of(//
			GET_ACCESS, (directory, _, edgeId, _) -> getAccess(directory, edgeId), //
			ADD_ROLE, (directory, actor, edgeId, p) -> {
				directory.addRole(actor, JsonUtils.getAsString(p, "userId"), edgeId, role(p));
				return new JsonObject();
			}, //
			REMOVE_ROLE, (directory, actor, edgeId, p) -> {
				directory.removeRole(actor, JsonUtils.getAsString(p, "userId"), edgeId, role(p));
				return new JsonObject();
			}, //
			ISSUE_KEY, (directory, actor, edgeId, _) -> {
				final var result = new JsonObject();
				result.addProperty("key", directory.issueKey(actor, edgeId));
				return result;
			}, //
			REVOKE_KEY, (directory, actor, edgeId, _) -> {
				directory.revokeKey(actor, edgeId);
				return new JsonObject();
			});

	private DirectoryRequests() {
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

	static JsonObject handle(Directory directory, String actor, String edgeId, String method, JsonObject params)
			throws OpenemsNamedException {
		return HANDLERS.get(method).handle(directory, actor, edgeId, params);
	}

	static JsonObject addSite(Directory directory, String actor, JsonObject params) throws OpenemsNamedException {
		directory.addSite(actor, new Site(JsonUtils.getAsString(params, "siteId"),
				JsonUtils.getAsString(params, "edgeId"), JsonUtils.getAsString(params, "name")), actor);
		return new JsonObject();
	}

	private static JsonObject getAccess(Directory directory, String edgeId) throws OpenemsNamedException {
		final var access = directory.getAccess(edgeId)
				.orElseThrow(() -> new OpenemsException("The Edge-ID is not registered"));
		final var roles = new JsonObject();
		new TreeMap<>(access.roles()).forEach((user, set) -> {
			final var array = new JsonArray();
			new TreeSet<>(set).forEach(role -> array.add(role.name()));
			roles.add(user, array);
		});
		final var result = new JsonObject();
		result.addProperty("siteId", access.site().siteId());
		result.addProperty("name", access.site().name());
		result.addProperty("hasKey", access.hasKey());
		result.add("roles", roles);
		return result;
	}

	private static EnerosRole role(JsonObject params) throws OpenemsNamedException {
		final var name = JsonUtils.getAsString(params, "role");
		for (var role : EnerosRole.values()) {
			if (role.name().equals(name)) {
				return role;
			}
		}
		throw new OpenemsException("The role is not valid");
	}
}
