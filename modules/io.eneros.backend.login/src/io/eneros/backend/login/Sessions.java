package io.eneros.backend.login;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.backend.login.Keycloak.RefusedException;
import io.eneros.backend.login.Keycloak.Tokens;

/**
 * The sessions of the logged-in users. Asks Keycloak again each time the access
 * token ends, and closes the connection when the login is not valid any more.
 */
final class Sessions {

	/** A session without a connection is forgotten after this time. */
	private static final Duration UNUSED = Duration.ofMinutes(2);

	/** An open UI connection. */
	interface Connection {
		/** The access token of the login, or null before the login and after the logout. */
		String token();

		void close();
	}

	interface Refresher {
		Tokens refresh(String refreshToken) throws IOException, InterruptedException;
	}

	private static final class Session {
		private final String userId;
		private volatile String refreshToken;
		private volatile Instant checkAt;
		private volatile Instant end;
		private volatile Instant lastUsed;
		private volatile boolean isChecking;

		private Session(Tokens t, Instant now) {
			this.userId = t.userId();
			this.lastUsed = now;
			this.update(t, now);
		}

		private void update(Tokens t, Instant now) {
			this.refreshToken = t.refreshToken();
			this.checkAt = now.plus(t.checkAfter());
			this.end = now.plus(t.validFor());
		}
	}

	private final Logger log = LoggerFactory.getLogger(Sessions.class);
	/** By the access token that the UI connection holds. */
	private final Map<String, Session> sessions = new ConcurrentHashMap<>();
	/** The connections that had a login at the last look. */
	private final Map<Connection, String> loggedIn = new HashMap<>();
	private final Refresher refresher;
	private final Executor executor;

	Sessions(Refresher refresher, Executor executor) {
		this.refresher = refresher;
		this.executor = executor;
	}

	void add(Tokens tokens, Instant now) {
		this.sessions.put(tokens.accessToken(), new Session(tokens, now));
	}

	boolean isValid(String token, Instant now) {
		final var s = this.sessions.get(token);
		return s != null && s.end.isAfter(now);
	}

	/** Ends a session, and returns its refresh token, or null if there is no such session. */
	String remove(String token) {
		final var s = this.sessions.remove(token);
		return s == null ? null : s.refreshToken;
	}

	/** Looks at all connections. Called once a second. */
	synchronized void check(Collection<Connection> connections, Instant now) {
		this.loggedIn.keySet().retainAll(connections);
		for (var c : List.copyOf(connections)) {
			final var token = c.token();
			if (token == null) {
				if (this.loggedIn.remove(c) != null) {
					// Logged out. OpenEMS would keep sending some data
					c.close();
				}
				continue;
			}
			this.loggedIn.put(c, token);
			final var s = this.sessions.get(token);
			if (s == null || !s.end.isAfter(now)) {
				this.log.info("Closed a connection, because its login has ended");
				this.sessions.remove(token);
				c.close();
				continue;
			}
			s.lastUsed = now;
			if (!s.isChecking && !s.checkAt.isAfter(now)) {
				s.isChecking = true;
				this.executor.execute(() -> this.refresh(token, s));
			}
		}
		this.sessions.values().removeIf(s -> s.lastUsed.plus(UNUSED).isBefore(now));
	}

	private void refresh(String token, Session s) {
		try {
			s.update(this.refresher.refresh(s.refreshToken), Instant.now());
		} catch (RefusedException e) {
			this.log.info("The login of user [{}] has ended", s.userId);
			this.sessions.remove(token);
		} catch (IOException e) {
			// The session stays open until its end, so that an outage of Keycloak locks nobody out
			this.log.warn("A login cannot be checked: {}", e.getMessage());
			s.checkAt = Instant.now().plusSeconds(30);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			s.isChecking = false;
		}
	}

	int size() {
		return this.sessions.size();
	}
}
