package io.eneros.edge.clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class NtpAnswerTest {

	private static final long ID = 0x1234567890abcdefL;
	private static final Instant NOW = Instant.parse("2026-12-29T08:00:00.250Z");

	private static ByteBuffer answer(int leap, int stratum, double rootDelay, double rootDispersion, Instant lastSync,
			Instant serverTime) {
		return ByteBuffer.allocate(NtpAnswer.LENGTH) //
				.put(0, (byte) (leap << 6 | 4 << 3 | 4)) //
				.put(1, (byte) stratum) //
				.putInt(4, (int) (long) (rootDelay * 65536)) //
				.putInt(8, (int) (long) (rootDispersion * 65536)) //
				.putLong(16, lastSync == null ? 0 : NtpAnswer.ntp(lastSync)) //
				.putLong(24, ID) //
				.putLong(32, NtpAnswer.ntp(serverTime)) //
				.putLong(40, NtpAnswer.ntp(serverTime));
	}

	private static NtpAnswer read(ByteBuffer answer, Instant systemTime) throws IOException {
		return NtpAnswer.read(answer.array(), NtpAnswer.LENGTH, ID, systemTime, systemTime);
	}

	@Test
	void theErrorIsTheSumOfOffsetHalfTheDelayAndDispersion() throws IOException {
		final var result = read(answer(0, 2, 0.5, 0.125, NOW.minusSeconds(60), NOW.minusSeconds(5)), NOW);
		assertTrue(result.isSynchronized());
		assertEquals(Duration.ofMillis(5375), result.error());
		assertEquals(Optional.of(NOW.minusSeconds(60)), result.lastSync());
	}

	@Test
	void aClockThatIsAheadOrBehindHasTheSameError() throws IOException {
		assertEquals(Duration.ofHours(1), read(answer(0, 2, 0, 0, NOW, NOW.plusSeconds(3600)), NOW).error());
		assertEquals(Duration.ofHours(1), read(answer(0, 2, 0, 0, NOW, NOW.minusSeconds(3600)), NOW).error());
	}

	@Test
	void aLargeDispersionIsNotReadAsNegative() throws IOException {
		assertEquals(Duration.ofSeconds(40_000), read(answer(0, 2, 0, 40_000L, NOW, NOW), NOW).error());
	}

	@Test
	void theCounterOfNtpCanStartAgain() throws IOException {
		final var before = Instant.parse("2036-02-07T06:28:15Z");
		final var after = Instant.parse("2036-02-07T06:28:17Z");
		final var result = read(answer(0, 2, 0, 0, before, after), before);
		assertEquals(Duration.ofSeconds(2), result.error());
		assertEquals(Optional.of(before), result.lastSync());
	}

	@Test
	void aClockWithoutBatteryThatStartsIn1970IsFarOff() throws IOException {
		final var result = read(answer(0, 2, 0, 0, NOW, NOW), Instant.EPOCH);
		assertEquals(Duration.between(Instant.EPOCH, NOW), result.error());
	}

	@Test
	void onlyASynchronizedTimeServiceCounts() throws IOException {
		assertFalse(read(answer(3, 2, 0, 0, NOW, NOW), NOW).isSynchronized());
		assertFalse(read(answer(0, 0, 0, 0, NOW, NOW), NOW).isSynchronized());
		assertFalse(read(answer(0, 16, 0, 0, NOW, NOW), NOW).isSynchronized());
		assertFalse(read(answer(0, 2, 0, 0, null, NOW), NOW).isSynchronized());
		assertTrue(read(answer(1, 15, 0, 0, NOW, NOW), NOW).isSynchronized());
	}

	@Test
	void otherAnswersAreRefused() {
		final var other = answer(0, 2, 0, 0, NOW, NOW).putLong(24, ID + 1);
		assertThrows(IOException.class, () -> read(other, NOW));
		final var request = answer(0, 2, 0, 0, NOW, NOW).put(0, (byte) 0x23);
		assertThrows(IOException.class, () -> read(request, NOW));
		assertThrows(IOException.class, () -> NtpAnswer.read(new byte[NtpAnswer.LENGTH], 47, ID, NOW, NOW));
	}
}
