package io.eneros.edge.clock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * The answer of the time service on this gateway to a normal NTP request (RFC
 * 5905, section 7.3).
 *
 * @param isSynchronized whether the time service has ever been synchronized
 * @param error          the largest error of the system clock: the correction
 *                       that is still to be made, half the delay to the time
 *                       source, and the dispersion, which grows without NTP
 * @param lastSync       the last synchronization
 */
record NtpAnswer(boolean isSynchronized, Duration error, Optional<Instant> lastSync) {

	static final int LENGTH = 48;

	private static final byte VERSION_4_CLIENT = 0x23;
	private static final int MODE_SERVER = 4;
	private static final int LEAP_NOT_SYNCHRONIZED = 3;
	private static final int STRATUM_NOT_SYNCHRONIZED = 16;
	/** From 1900, where NTP starts, to 1970. */
	private static final long SECONDS_1900_TO_1970 = 2_208_988_800L;

	private static final int ROOT_DELAY = 4;
	private static final int ROOT_DISPERSION = 8;
	private static final int REFERENCE = 16;
	private static final int ORIGIN = 24;
	private static final int RECEIVE = 32;
	private static final int TRANSMIT = 40;

	/**
	 * Creates a request.
	 *
	 * @param id a random number, which the answer must repeat
	 * @return the bytes to send
	 */
	static byte[] request(long id) {
		return ByteBuffer.allocate(LENGTH).put(0, VERSION_4_CLIENT).putLong(TRANSMIT, id).array();
	}

	/**
	 * Reads an answer.
	 *
	 * @param bytes    the bytes that arrived
	 * @param length   their number
	 * @param id       the number in the request
	 * @param sent     the system time when the request was sent
	 * @param received the system time when the answer arrived
	 * @return the answer
	 * @throws IOException if this is not an answer to the request
	 */
	static NtpAnswer read(byte[] bytes, int length, long id, Instant sent, Instant received) throws IOException {
		if (length < LENGTH) {
			throw new IOException("The answer of the time service is too short");
		}
		final var b = ByteBuffer.wrap(bytes);
		if ((b.get(0) & 7) != MODE_SERVER || b.getLong(ORIGIN) != id) {
			throw new IOException("The answer of the time service does not belong to the request");
		}
		final var leap = b.get(0) >> 6 & 3;
		final var stratum = b.get(1) & 0xff;
		// Differences of NTP times stay correct when its counter starts again in 2036
		final var offset = (seconds(b.getLong(RECEIVE) - ntp(sent)) + seconds(b.getLong(TRANSMIT) - ntp(received))) / 2;
		final var error = Math.abs(offset) + shortFormat(b.getInt(ROOT_DELAY)) / 2 + shortFormat(b.getInt(ROOT_DISPERSION));
		final var reference = b.getLong(REFERENCE);
		return new NtpAnswer(//
				leap != LEAP_NOT_SYNCHRONIZED && stratum > 0 && stratum < STRATUM_NOT_SYNCHRONIZED && reference != 0, //
				duration(error), //
				reference == 0 ? Optional.empty() : Optional.of(received.plus(duration(seconds(reference - ntp(received))))));
	}

	/** The system time as an NTP time: seconds in the upper 32 bits, fractions in the lower. */
	static long ntp(Instant time) {
		return (time.getEpochSecond() + SECONDS_1900_TO_1970 << 32) | ((long) time.getNano() << 32) / 1_000_000_000L;
	}

	private static double seconds(long difference) {
		return difference / 0x1p32;
	}

	private static double shortFormat(int value) {
		return Integer.toUnsignedLong(value) / 0x1p16;
	}

	private static Duration duration(double seconds) {
		return Duration.ofMillis(Math.round(seconds * 1000));
	}
}
