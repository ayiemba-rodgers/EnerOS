package io.eneros.backend.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.eneros.backend.login.Keycloak.RefusedException;
import io.eneros.backend.login.Keycloak.Tokens;

class SessionsTest {

	private static final class TestConnection implements Sessions.Connection {
		private String token;
		private boolean isClosed;

		private TestConnection(String token) {
			this.token = token;
		}

		@Override
		public String token() {
			return this.token;
		}

		@Override
		public void close() {
			this.isClosed = true;
		}
	}

	private final Instant now = Instant.now();
	private int refreshed;
	private IOException answer;
	private final Sessions sut = new Sessions(refreshToken -> {
		this.refreshed++;
		if (this.answer != null) {
			throw this.answer;
		}
		assertEquals("r" + this.refreshed, refreshToken);
		return tokens("other", "r" + (this.refreshed + 1));
	}, Runnable::run);

	private static Tokens tokens(String accessToken, String refreshToken) {
		return new Tokens("u", "n", accessToken, refreshToken, Duration.ofSeconds(300), Duration.ofHours(12));
	}

	private void check(Instant at, TestConnection... connections) {
		this.sut.check(List.of(connections), at);
	}

	@Test
	void keepsValidSessionsAndAsksAgain() {
		final var c = new TestConnection("a");
		this.sut.add(tokens("a", "r1"), this.now);
		this.check(this.now.plusSeconds(299), c);
		assertEquals(0, this.refreshed);
		this.check(this.now.plusSeconds(301), c);
		this.check(this.now.plusSeconds(650), c);
		assertEquals(2, this.refreshed);
		assertFalse(c.isClosed);
		assertTrue(this.sut.isValid("a", this.now));
	}

	@Test
	void closesTheConnectionWhenKeycloakEndsTheLogin() {
		final var a = new TestConnection("a");
		final var b = new TestConnection("b");
		this.sut.add(tokens("a", "r1"), this.now.minusSeconds(400));
		this.sut.add(tokens("b", "r9"), this.now);
		this.answer = new RefusedException("");
		this.check(this.now, a, b);
		this.check(this.now.plusSeconds(1), a, b);
		assertTrue(a.isClosed);
		assertFalse(b.isClosed);
		assertFalse(this.sut.isValid("a", this.now));
	}

	@Test
	void anOutageOfKeycloakEndsASessionOnlyAtItsEnd() {
		final var c = new TestConnection("a");
		this.sut.add(tokens("a", "r1"), this.now);
		this.answer = new IOException("");
		this.check(this.now.plus(Duration.ofHours(11)), c);
		this.check(this.now.plus(Duration.ofHours(11)).plusSeconds(1), c);
		assertFalse(c.isClosed);
		this.check(this.now.plus(Duration.ofHours(12)), c);
		assertTrue(c.isClosed);
	}

	@Test
	void closesAnUnknownLoginAndALogout() {
		final var unknown = new TestConnection("x");
		final var loggedOut = new TestConnection("a");
		final var loginPage = new TestConnection(null);
		this.sut.add(tokens("a", "r1"), this.now);
		this.check(this.now, unknown, loggedOut, loginPage);
		assertTrue(unknown.isClosed);
		assertFalse(loggedOut.isClosed);
		assertEquals("r1", this.sut.remove("a"));
		assertNull(this.sut.remove("a"));
		loggedOut.token = null;
		this.check(this.now.plusSeconds(1), loggedOut, loginPage);
		assertTrue(loggedOut.isClosed);
		assertFalse(loginPage.isClosed);
	}

	@Test
	void forgetsSessionsWithoutAConnection() {
		this.sut.add(tokens("a", "r1"), this.now);
		this.check(this.now.plusSeconds(60));
		assertEquals(1, this.sut.size());
		this.check(this.now.plusSeconds(121));
		assertEquals(0, this.sut.size());
	}
}
