package io.eneros.edge.access;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class PasswordLimitTest {

	/** The clock of Java can start at any value, also a negative one. */
	private long now = -Duration.ofDays(1).toNanos();
	private int tried;
	private final PasswordLimit sut = new PasswordLimit(() -> this.now);

	/** Tries a password, and returns true if it was checked and right. */
	private boolean login(String name, boolean isRight) {
		return this.login(name, "password " + this.tried, isRight);
	}

	private boolean login(String name, String password, boolean isRight) {
		return this.sut.attempt(name, password, () -> {
			this.tried++;
			return isRight ? Optional.of(name) : Optional.empty();
		}).isPresent();
	}

	private void wrong(int count) {
		for (var i = 0; i < count; i++) {
			this.login("a", false);
		}
	}

	private void pass(Duration time) {
		this.now += time.toNanos();
	}

	@Test
	void tenWrongPasswordsLockTheLoginForOneMinute() {
		this.wrong(9);
		assertEquals(true, this.login("a", true));
		this.wrong(1);
		assertEquals(false, this.login("a", true));
		this.wrong(1000);
		assertEquals(11, this.tried);
		this.pass(Duration.ofSeconds(59));
		assertEquals(false, this.login("a", true));
		this.pass(Duration.ofSeconds(1));
		assertEquals(true, this.login("a", true));
	}

	@Test
	void eachFurtherRoundLocksLongerUpToFifteenMinutes() {
		for (var round = 1; round <= 20; round++) {
			this.wrong(10);
			final var lock = Duration.ofMinutes(Math.min(round, 15));
			this.pass(lock.minusSeconds(1));
			assertEquals(false, this.login("a", true), "round " + round);
			this.pass(Duration.ofSeconds(1));
			assertEquals(true, this.login("a", true), "round " + round);
		}
	}

	@Test
	void aRightPasswordDoesNotResetTheCount() {
		for (var i = 0; i < 10; i++) {
			this.login("a", true);
			this.login("a", false);
		}
		assertEquals(false, this.login("a", true));
	}

	@Test
	void wrongPasswordsAreForgottenAfterTwelveHours() {
		this.wrong(9);
		this.pass(Duration.ofHours(12));
		this.wrong(9);
		assertEquals(true, this.login("a", true));
	}

	@Test
	void theSameWrongPasswordAgainIsNotCounted() {
		for (var i = 0; i < 9; i++) {
			this.login("a", "wrong " + i, false);
			this.login("a", "wrong " + i, false);
		}
		assertEquals(true, this.login("a", true));
		this.login("a", "wrong 9", false);
		assertEquals(false, this.login("a", true));
	}

	@Test
	void eachLoginHasItsOwnCount() {
		this.wrong(10);
		assertEquals(false, this.login("a", true));
		assertEquals(true, this.login("b", true));
	}
}
