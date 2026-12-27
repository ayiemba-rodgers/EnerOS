package io.eneros.edge.access;

import java.lang.reflect.InvocationTargetException;
import java.util.function.Supplier;

import org.java_websocket.framing.CloseFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsError;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.jsonrpc.base.GenericJsonrpcResponseSuccess;
import io.openems.common.jsonrpc.base.JsonrpcNotification;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.base.JsonrpcResponse;
import io.openems.common.jsonrpc.base.JsonrpcResponseError;
import io.openems.common.jsonrpc.request.AuthenticateWithPasswordRequest;
import io.openems.common.jsonrpc.request.AuthenticateWithTokenRequest;
import io.openems.common.jsonrpc.request.LogoutRequest;
import io.openems.common.jsonrpc.response.AuthenticateResponse;
import io.openems.common.websocket.WsData;
import io.openems.edge.common.jsonapi.Call;
import io.openems.edge.common.jsonapi.JsonApi;
import io.openems.edge.common.jsonapi.JsonApiBuilder;
import io.openems.edge.common.jsonapi.JsonApiEndpoint;
import io.openems.edge.common.jsonapi.Key;
import io.openems.edge.common.user.User;
import io.openems.edge.common.user.UserService;

/**
 * Stands in front of one group of requests of the local UI. It handles the login
 * and logout itself, and refuses every other request without a login. OpenEMS
 * answers many of them to anybody. It also refuses system commands, because they
 * can read every secret on the Edge.
 */
final class LoginGate implements JsonApi {

	/** OpenEMS stores the data of the connection in each call under this name. */
	private static final Key<WsData> CONNECTION = new Key<>("wsData", WsData.class);
	private static final String SYSTEM_COMMAND = "executeSystemCommand";

	private record UiConnection(WsData data) implements Sessions.Connection {

		/**
		 * Sets the user of the connection, or null. The class of the data is not public
		 * in OpenEMS. The token is never given to it, because it writes it to the log.
		 */
		private void setUser(User user) {
			try {
				this.data.getClass().getMethod("setUser", User.class).invoke(this.data, user);
			} catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
				throw new IllegalStateException("The local login does not work with this OpenEMS version", e);
			}
		}

		@Override
		public boolean isOpen() {
			return this.data.getWebsocket().isOpen();
		}

		/**
		 * Drops the connection. After a normal close, the OpenEMS UI would stay empty
		 * instead of connecting again and showing the login form.
		 */
		@Override
		public void close() {
			this.data.getWebsocket().closeConnection(CloseFrame.ABNORMAL_CLOSE, "The login has ended");
		}

		@Override
		public void send(JsonrpcNotification message) {
			this.data.send(message);
		}
	}

	/** The answer to a login. OpenEMS can write it to the log, so its text has no token. */
	private static final class LoginResponse extends AuthenticateResponse {

		private LoginResponse(JsonrpcRequest request, String token, User user) {
			super(request.getId(), token, user, user.getLanguage());
		}

		@Override
		public JsonObject toJsonObject() {
			final var json = super.toJsonObject();
			json.getAsJsonObject("result").addProperty("token", "***");
			return json;
		}
	}

	private final Logger log = LoggerFactory.getLogger(LoginGate.class);
	private final JsonApi original;
	private final Sessions sessions;
	private final Supplier<UserService> users;

	LoginGate(JsonApi original, Sessions sessions, Supplier<UserService> users) {
		this.original = original;
		this.sessions = sessions;
		this.users = users;
	}

	@Override
	public void buildJsonApiRoutes(JsonApiBuilder builder) {
		final var requests = new JsonApiBuilder();
		this.original.buildJsonApiRoutes(requests);
		requests.getEndpoints().forEach((method, endpoint) -> {
			switch (method) {
			case AuthenticateWithPasswordRequest.METHOD -> builder.rpc(method, this::loginWithPassword);
			case AuthenticateWithTokenRequest.METHOD -> builder.rpc(method, this::loginWithToken);
			case LogoutRequest.METHOD -> builder.rpc(method, this::logout);
			default -> builder.rpc(method, call -> this.handle(requests, endpoint, call));
			}
		});
	}

	private void handle(JsonApiBuilder requests, JsonApiEndpoint endpoint,
			Call<JsonrpcRequest, JsonrpcResponse> call) {
		if (!this.sessions.isLoggedIn(new UiConnection(call.get(CONNECTION)))) {
			refuse(call);
		} else if (hasSystemCommand(call.getRequest().toJsonObject())) {
			this.log.warn("Refused a system command from the local UI");
			refuse(call, OpenemsError.COMMON_ROLE_ACCESS_DENIED.exception(SYSTEM_COMMAND, "no local user"));
		} else {
			endpoint.handle(requests, call);
		}
	}

	/** A request can hold another request, on any level. */
	static boolean hasSystemCommand(JsonElement json) {
		if (json.isJsonObject()) {
			return json.getAsJsonObject().entrySet().stream()
					.anyMatch(e -> e.getKey().equals("method") && e.getValue().isJsonPrimitive()
							&& e.getValue().getAsString().equals(SYSTEM_COMMAND) || hasSystemCommand(e.getValue()));
		}
		return json.isJsonArray() && json.getAsJsonArray().asList().stream().anyMatch(LoginGate::hasSystemCommand);
	}

	private void loginWithPassword(Call<JsonrpcRequest, JsonrpcResponse> call) throws Exception {
		final var password = AuthenticateWithPasswordRequest.from(call.getRequest()).password;
		final var service = this.users.get();
		final var user = service == null ? null : service.authenticate(password).orElse(null);
		final var connection = new UiConnection(call.get(CONNECTION));
		if (user == null) {
			this.refuseLogin(connection, call);
			return;
		}
		connection.setUser(user);
		this.answer(call, this.sessions.start(connection, user.getId()), user);
	}

	private void loginWithToken(Call<JsonrpcRequest, JsonrpcResponse> call) throws Exception {
		final var token = AuthenticateWithTokenRequest.from(call.getRequest()).getToken();
		final var service = this.users.get();
		final var connection = new UiConnection(call.get(CONNECTION));
		final var userId = this.sessions.resume(connection, token);
		final var user = userId == null || service == null ? null : service.getUserById(userId).orElse(null);
		if (user == null) {
			this.refuseLogin(connection, call);
			return;
		}
		connection.setUser(user);
		this.answer(call, token, user);
	}

	private void answer(Call<JsonrpcRequest, JsonrpcResponse> call, String token, User user) {
		this.log.info("User [{}] logged in locally", user.getId());
		call.setResponse(new LoginResponse(call.getRequest(), token, user));
	}

	private void logout(Call<JsonrpcRequest, JsonrpcResponse> call) {
		final var connection = new UiConnection(call.get(CONNECTION));
		connection.setUser(null);
		this.sessions.end(connection);
		call.setResponse(new GenericJsonrpcResponseSuccess(call.getRequest().getId()));
	}

	private void refuseLogin(UiConnection connection, Call<JsonrpcRequest, JsonrpcResponse> call) {
		connection.setUser(null);
		this.sessions.end(connection);
		refuse(call);
	}

	private static void refuse(Call<JsonrpcRequest, JsonrpcResponse> call) {
		refuse(call, OpenemsError.COMMON_AUTHENTICATION_FAILED.exception());
	}

	private static void refuse(Call<JsonrpcRequest, JsonrpcResponse> call, OpenemsNamedException reason) {
		call.setResponse(new JsonrpcResponseError(call.getRequest().getId(), reason));
	}
}
