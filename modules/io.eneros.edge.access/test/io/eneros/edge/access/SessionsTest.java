package io.eneros.edge.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import io.openems.common.jsonrpc.base.JsonrpcNotification;

class SessionsTest {

	private static final class Tab implements Sessions.Connection {
		private boolean isOpen = true;

		@Override
		public boolean isOpen() {
			return this.isOpen;
		}

		@Override
		public void close() {
			this.isOpen = false;
		}

		@Override
		public void send(JsonrpcNotification message) {
			// not used here
		}
	}

	private long now;
	private final Sessions sut = new Sessions(() -> this.now);
	private final Tab one = new Tab();
	private final Tab two = new Tab();

	@Test
	void aConnectionWithoutALoginIsNotLoggedIn() {
		this.sut.start(this.one, "guest");
		assertTrue(this.sut.isLoggedIn(this.one));
		assertFalse(this.sut.isLoggedIn(this.two));
		assertNull(this.sut.resume(this.two, "unknown"));
	}

	@Test
	void aTokenContinuesTheSession() {
		final var token = this.sut.start(this.one, "guest");
		this.one.close();
		this.sut.check();
		assertEquals("guest", this.sut.resume(this.two, token));
		assertTrue(this.sut.isLoggedIn(this.two));
	}

	@Test
	void theLogoutEndsTheSessionOnAllConnections() {
		final var token = this.sut.start(this.one, "guest");
		this.sut.resume(this.two, token);
		this.sut.end(this.one);
		assertFalse(this.sut.isLoggedIn(this.one));
		assertFalse(this.sut.isLoggedIn(this.two));
		assertNull(this.sut.resume(new Tab(), token));
		// Closed a little later, so that the answer to the logout can be sent
		assertTrue(this.one.isOpen);
		this.sut.check();
		assertFalse(this.one.isOpen);
		assertFalse(this.two.isOpen);
	}

	@Test
	void theLogoutLeavesOtherSessionsOpen() {
		final var a = this.sut.start(this.one, "guest");
		final var b = this.sut.start(this.two, "guest");
		assertNotEquals(a, b);
		this.sut.end(this.one);
		this.sut.check();
		assertTrue(this.sut.isLoggedIn(this.two));
		assertTrue(this.two.isOpen);
	}

	@Test
	void aSessionEndsAfterTwelveHoursAlsoWhenItIsUsed() {
		final var token = this.sut.start(this.one, "guest");
		this.now += Duration.ofHours(12).toNanos() - 1;
		assertEquals("guest", this.sut.resume(this.one, token));
		this.sut.check();
		assertTrue(this.one.isOpen);
		this.now++;
		assertFalse(this.sut.isLoggedIn(this.one));
		assertNull(this.sut.resume(this.two, token));
		this.sut.check();
		assertFalse(this.one.isOpen);
	}
}
