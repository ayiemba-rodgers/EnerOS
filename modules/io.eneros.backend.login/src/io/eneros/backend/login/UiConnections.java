package io.eneros.backend.login;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import org.java_websocket.WebSocket;

import io.openems.backend.common.uiwebsocket.UiWebsocket;
import io.openems.common.websocket.AbstractWebsocketServer;

/**
 * Finds the open UI connections. OpenEMS offers no way to close one, so this
 * class reads the field {@code server} of its UI connection and the method
 * {@code getToken} of the attached data. It fails at the start if a new OpenEMS
 * version does not have them.
 */
final class UiConnections {

	/** {@code ui/eneros-login.js} opens the start page, and so the login page, on this code. */
	private static final int LOGIN_ENDED = 4001;

	private record OpenConnection(WebSocket ws, Method getToken) implements Sessions.Connection {

		@Override
		public String token() {
			final var data = this.ws.getAttachment();
			if (data == null) {
				return null;
			}
			try {
				return ((Optional<?>) this.getToken.invoke(data)).map(String.class::cast).orElse(null);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}

		@Override
		public void close() {
			this.ws.close(LOGIN_ENDED, "The login has ended");
		}
	}

	final UiWebsocket ui;
	private final Field server;
	private final Method getToken;

	UiConnections(UiWebsocket ui) throws ReflectiveOperationException {
		this.ui = ui;
		this.server = ui.getClass().getDeclaredField("server");
		if (!AbstractWebsocketServer.class.isAssignableFrom(this.server.getType())) {
			throw new NoSuchFieldException("server has another type");
		}
		this.server.setAccessible(true);
		this.getToken = Class.forName(ui.getClass().getPackageName() + ".WsData", false, ui.getClass().getClassLoader())
				.getMethod("getToken");
		if (this.getToken.getReturnType() != Optional.class) {
			throw new NoSuchMethodException("getToken returns another type");
		}
	}

	List<Sessions.Connection> get() {
		try {
			final var s = (AbstractWebsocketServer<?>) this.server.get(this.ui);
			return s == null ? List.of()
					: s.getConnections().stream()
							.<Sessions.Connection>map(ws -> new OpenConnection(ws, this.getToken)).toList();
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
