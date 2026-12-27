package io.eneros.edge.access;

import org.osgi.service.event.Event;
import org.osgi.service.event.EventHandler;

import io.openems.common.jsonrpc.notification.EdgeConfigNotification;
import io.openems.common.jsonrpc.notification.EdgeRpcNotification;
import io.openems.common.types.EdgeConfig;
import io.openems.edge.common.event.EdgeEventConstants;

/**
 * Sends the configuration to the local UI after a change, but only to
 * connections with a login. OpenEMS would send it to every open connection.
 */
final class ConfigSender implements EventHandler {

	static final String TOPIC = EdgeEventConstants.TOPIC_CONFIG_UPDATE;
	/** The ID that OpenEMS gives every Edge in its local UI. */
	private static final String EDGE_ID = "0";

	private final Sessions sessions;

	ConfigSender(Sessions sessions) {
		this.sessions = sessions;
	}

	@Override
	public void handleEvent(Event event) {
		final var connections = this.sessions.loggedIn();
		if (!connections.isEmpty()
				&& event.getProperty(EdgeEventConstants.TOPIC_CONFIG_UPDATE_KEY) instanceof EdgeConfig config) {
			final var message = new EdgeRpcNotification(EDGE_ID, new EdgeConfigNotification(config));
			connections.forEach(c -> c.send(message));
		}
	}
}
