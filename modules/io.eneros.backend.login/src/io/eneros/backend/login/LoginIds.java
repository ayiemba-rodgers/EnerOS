package io.eneros.backend.login;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The IDs of started logins and their PKCE code verifiers. A verifier is
 * calculated from the ID and a key that only this process knows. So nothing is
 * stored, and nobody can fill the memory by starting logins. A changed ID gives
 * another verifier, which Keycloak refuses.
 */
final class LoginIds {

	/** How long a user can take on the pages of Keycloak. */
	static final Duration TIME = Duration.ofMinutes(30);

	private static final Pattern ID = Pattern.compile("([0-9]{1,15})\\.[A-Za-z0-9_-]{43}");

	private final SecureRandom random = new SecureRandom();
	private final SecretKeySpec key;

	LoginIds() {
		this.key = new SecretKeySpec(this.randomBytes(), "HmacSHA256");
	}

	private byte[] randomBytes() {
		final var bytes = new byte[32];
		this.random.nextBytes(bytes);
		return bytes;
	}

	String create(Instant now) {
		return now.toEpochMilli() + "." + text(this.randomBytes());
	}

	/** Gets the code verifier, or null if the ID is not valid or too old. */
	String codeVerifier(String id, Instant now) {
		final var m = ID.matcher(id);
		if (!m.matches()) {
			return null;
		}
		final var age = Duration.between(Instant.ofEpochMilli(Long.parseLong(m.group(1))), now);
		if (age.isNegative() || age.compareTo(TIME) > 0) {
			return null;
		}
		try {
			final var mac = Mac.getInstance("HmacSHA256");
			mac.init(this.key);
			return text(mac.doFinal(id.getBytes(UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Gets the code challenge (S256) of a code verifier. */
	static String challenge(String codeVerifier) {
		try {
			return text(MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String text(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
