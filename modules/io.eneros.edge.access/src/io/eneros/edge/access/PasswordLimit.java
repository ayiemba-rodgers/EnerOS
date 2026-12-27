package io.eneros.edge.access;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Locks the login after repeated wrong passwords, with the same limits as the
 * Keycloak login. A lock ends by itself.
 */
final class PasswordLimit {

	static final int WRONG_PASSWORDS = 10;
	/** Added for each further round of wrong passwords. */
	static final Duration LOCK = Duration.ofMinutes(1);
	static final Duration LONGEST_LOCK = Duration.ofMinutes(15);
	/** Wrong passwords are forgotten after this time without another one. */
	static final Duration FORGET = Duration.ofHours(12);

	private static final class Count {
		private int wrong;
		private long last;
		private long lock; // the length of the current lock
		private byte[] lastPassword; // the last wrong one, hashed
	}

	private final Logger log = LoggerFactory.getLogger(PasswordLimit.class);
	private final byte[] salt = new byte[16];
	private final Map<String, Count> counts = new HashMap<>();
	/** Not the time of day, which can jump on an Edge. */
	private final LongSupplier nanos;

	PasswordLimit(LongSupplier nanos) {
		this.nanos = nanos;
		new SecureRandom().nextBytes(this.salt);
	}

	/**
	 * Tries a login, or refuses it while it is locked. The same wrong password again
	 * is not counted, because the OpenEMS UI sends each refused password twice.
	 *
	 * @param name the login that is counted. Only a few fixed names may be used
	 */
	synchronized <T> Optional<T> attempt(String name, String password, Supplier<Optional<T>> login) {
		final var count = this.counts.computeIfAbsent(name, _ -> new Count());
		final var since = this.nanos.getAsLong() - count.last;
		if (count.lock > 0 && since < count.lock) {
			return Optional.empty();
		}
		if (count.wrong > 0 && since >= FORGET.toNanos()) {
			count.wrong = 0;
		}
		final var result = login.get();
		if (result.isEmpty() && !this.isRepeated(count, password)) {
			count.wrong++;
			count.last = this.nanos.getAsLong();
			count.lock = 0;
			if (count.wrong % WRONG_PASSWORDS == 0) {
				final var rounds = Math.min(count.wrong / WRONG_PASSWORDS, LONGEST_LOCK.dividedBy(LOCK));
				final var lock = LOCK.multipliedBy(rounds);
				count.lock = lock.toNanos();
				this.log.warn("{} wrong passwords for the local login [{}]. It is locked for {} min", count.wrong, name,
						lock.toMinutes());
			}
		}
		// A right password does not reset the count. The login needs no user name, so anybody
		// who knows the password of one user could otherwise guess those of the others
		return result;
	}

	private boolean isRepeated(Count count, String password) {
		try {
			final var digest = MessageDigest.getInstance("SHA-256");
			digest.update(this.salt);
			final var hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
			final var isRepeated = count.wrong > 0 && MessageDigest.isEqual(hash, count.lastPassword);
			count.lastPassword = hash;
			return isRepeated;
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // every Java has it
		}
	}
}
