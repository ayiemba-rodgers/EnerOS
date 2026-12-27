package io.eneros.backend.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class LoginIdsTest {

	private static final Instant T = Instant.parse("2026-12-27T10:00:00Z");
	private final LoginIds sut = new LoginIds();

	@Test
	void theVerifierBelongsToTheId() {
		final var id = this.sut.create(T);
		final var verifier = this.sut.codeVerifier(id, T.plusSeconds(1799));
		assertTrue(verifier.matches("[A-Za-z0-9_-]{43}"));
		assertEquals(verifier, this.sut.codeVerifier(id, T));
		assertNotEquals(verifier, this.sut.codeVerifier(this.sut.create(T), T));
		assertNotEquals(verifier, new LoginIds().codeVerifier(id, T));
		// A later time in the ID gives another verifier
		final var later = T.plusSeconds(5000);
		assertNotEquals(verifier,
				this.sut.codeVerifier(later.toEpochMilli() + id.substring(id.indexOf('.')), later));
	}

	@Test
	void refusesOldAndInvalidIds() {
		final var id = this.sut.create(T);
		assertNull(this.sut.codeVerifier(id, T.plusSeconds(1801)));
		assertNull(this.sut.codeVerifier(id, T.minusSeconds(1)));
		for (var bad : List.of("", "x", id + "x", id.substring(1).replace(".", ""), "9".repeat(30) + id)) {
			assertNull(this.sut.codeVerifier(bad, T), bad);
		}
	}

	@Test
	void calculatesTheChallengeOfTheStandard() {
		// Example in RFC 7636, appendix B
		assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
				LoginIds.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
	}
}
