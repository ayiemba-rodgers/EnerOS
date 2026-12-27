package io.eneros.edge.access;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.openems.common.jsonrpc.base.JsonrpcNotification;

/** The sessions of the local UI. A session ends at the logout, and after 12 hours. */
final class Sessions {

	/** The same time as for a login on Keycloak. */
	static final Duration LENGTH = Duration.ofHours(12);

	/** An open connection of the local UI. */
	interface Connection {
		boolean isOpen();

		void close();

		void send(JsonrpcNotification message);
	}

	private static final class Session {
		private final String userId;
		private final long start;
		private final Set<Connection> connections = new HashSet<>();

		private Session(String userId, long start) {
			this.userId = userId;
			this.start = start;
		}
	}

	private final Logger log = LoggerFactory.getLogger(Sessions.class);
	private final Map<String, Session> byToken = new HashMap<>();
	/** Logged-out connections, which are closed after their last answer was sent. */
	private final List<Connection> toClose = new ArrayList<>();
	/** Not the time of day, which can jump on an Edge. */
	private final LongSupplier nanos;

	Sessions(LongSupplier nanos) {
		this.nanos = nanos;
	}

	/** Starts a session and returns its token. */
	synchronized String start(Connection connection, String userId) {
		this.leave(connection);
		final var session = new Session(userId, this.nanos.getAsLong());
		session.connections.add(connection);
		final var token = UUID.randomUUID().toString();
		this.byToken.put(token, session);
		return token;
	}

	/** Continues a session on another connection. Returns the user, or null if it has ended. */
	synchronized String resume(Connection connection, String token) {
		final var session = this.byToken.get(token);
		if (session == null || this.hasEnded(session)) {
			return null;
		}
		this.leave(connection);
		session.connections.add(connection);
		return session.userId;
	}

	synchronized boolean isLoggedIn(Connection connection) {
		return this.byToken.values().stream()
				.anyMatch(s -> s.connections.contains(connection) && !this.hasEnded(s));
	}

	/** Returns the open connections of all sessions. */
	synchronized List<Connection> loggedIn() {
		return this.byToken.values().stream().filter(s -> !this.hasEnded(s)).flatMap(s -> s.connections.stream())
				.filter(Connection::isOpen).toList();
	}

	/** Ends the session of a connection, on all its connections. */
	synchronized void end(Connection connection) {
		this.byToken.values().removeIf(s -> {
			if (!s.connections.contains(connection)) {
				return false;
			}
			this.toClose.addAll(s.connections);
			return true;
		});
	}

	synchronized void endAll() {
		this.byToken.values().forEach(s -> s.connections.forEach(Connection::close));
		this.byToken.clear();
	}

	/** Closes the connections of ended sessions. Called once a second. */
	synchronized void check() {
		// OpenEMS would keep sending data on an open connection
		this.toClose.forEach(Connection::close);
		this.toClose.clear();
		this.byToken.values().removeIf(s -> {
			if (this.hasEnded(s)) {
				this.log.info("The local session of user [{}] has ended", s.userId);
				s.connections.forEach(Connection::close);
				return true;
			}
			s.connections.removeIf(c -> !c.isOpen());
			return false;
		});
	}

	private void leave(Connection connection) {
		this.byToken.values().forEach(s -> s.connections.remove(connection));
	}

	private boolean hasEnded(Session session) {
		return this.nanos.getAsLong() - session.start >= LENGTH.toNanos();
	}
}
