package io.eneros.edge.clock;

import static io.eneros.edge.clock.api.ClockState.NOT_SYNCHRONIZED;
import static io.eneros.edge.clock.api.ClockState.SYNCHRONIZED;
import static io.eneros.edge.clock.api.ClockState.UNKNOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.eneros.edge.clock.api.ClockState;

class ClockCheckTest {

	private static final Instant LAST_SYNC = Instant.parse("2026-12-29T08:00:00Z");

	private long nanos = TimeUnit.HOURS.toNanos(1);
	private long system = LAST_SYNC.toEpochMilli();
	private final ClockCheck sut = new ClockCheck(() -> this.nanos, () -> this.system);

	private void wait(int seconds) {
		this.nanos += TimeUnit.SECONDS.toNanos(seconds);
		this.system += TimeUnit.SECONDS.toMillis(seconds);
	}

	private void answers(boolean isSynchronized, long errorMillis) {
		this.sut.ask(() -> new NtpAnswer(isSynchronized, Duration.ofMillis(errorMillis), Optional.of(LAST_SYNC)));
	}

	private void isSilent() {
		this.sut.ask(() -> {
			throw new IOException("no answer");
		});
	}

	private ClockState state() {
		return this.sut.status().state();
	}

	private Object shown(ClockCheck.ChannelId channel) {
		this.sut.update();
		this.sut.channel(channel).nextProcessImage();
		return this.sut.channel(channel).value().get();
	}

	@Test
	void nothingIsKnownBeforeTheFirstAnswer() {
		assertEquals(UNKNOWN, this.state());
		assertFalse(this.sut.status().isSynchronized());
	}

	@Test
	void theLimitDecides() {
		this.answers(true, 1000);
		assertEquals(SYNCHRONIZED, this.state());
		assertTrue(this.sut.status().isSynchronized());
		assertEquals(Optional.of(LAST_SYNC), this.sut.status().lastSync());
		this.answers(true, 1001);
		assertEquals(NOT_SYNCHRONIZED, this.state());
		assertEquals(Optional.of(Duration.ofMillis(1001)), this.sut.status().estimatedError());
	}

	@Test
	void aClockThatWasNeverSynchronizedIsNotTrusted() {
		this.answers(false, 0);
		assertEquals(NOT_SYNCHRONIZED, this.state());
		assertEquals(Optional.empty(), this.sut.status().estimatedError());
	}

	@Test
	void anOldAnswerDoesNotCount() {
		this.answers(true, 1);
		this.wait(20);
		this.isSilent();
		assertEquals(SYNCHRONIZED, this.state());
		this.wait(1);
		this.isSilent();
		assertEquals(UNKNOWN, this.state());
		this.answers(true, 1);
		assertEquals(SYNCHRONIZED, this.state());
	}

	@Test
	void aClockThatIsChangedAfterTheAnswerIsNotTrusted() {
		for (var change : new long[] { 5_000, -5_000 }) {
			this.answers(true, 1);
			this.system += change;
			assertEquals(NOT_SYNCHRONIZED, this.state());
			this.answers(true, 1);
			assertEquals(SYNCHRONIZED, this.state());
		}
	}

	@Test
	void theLimitCanBeSet() {
		assertEquals(1123, this.sut.use(50, 1123));
		this.answers(true, 51);
		assertEquals(NOT_SYNCHRONIZED, this.state());
		assertEquals(false, this.shown(ClockCheck.ChannelId.SETTINGS_NOT_VALID));
	}

	@Test
	void theDefaultReplacesASettingThatIsNotValid() {
		for (var value : new int[] { 0, -1, 10_001 }) {
			assertEquals(ClockCheck.DEFAULT_PORT, this.sut.use(value, 0));
			this.answers(true, 1000);
			assertEquals(SYNCHRONIZED, this.state());
			this.answers(true, 1001);
			assertEquals(NOT_SYNCHRONIZED, this.state());
			assertEquals(true, this.shown(ClockCheck.ChannelId.SETTINGS_NOT_VALID));
		}
	}

	@Test
	void theStatusIsShown() {
		assertEquals(true, this.shown(ClockCheck.ChannelId.STATE_UNKNOWN));
		assertEquals("Clock:UNKNOWN", this.sut.debugLog());
		this.answers(true, 12);
		assertEquals(true, this.shown(ClockCheck.ChannelId.SYNCHRONIZED));
		assertEquals(12L, this.shown(ClockCheck.ChannelId.ESTIMATED_ERROR));
		assertEquals(LAST_SYNC.getEpochSecond(), this.shown(ClockCheck.ChannelId.LAST_SYNCHRONIZATION));
		assertEquals(false, this.shown(ClockCheck.ChannelId.STATE_UNKNOWN));
		assertEquals(null, this.sut.debugLog());
		this.answers(true, 5000);
		assertEquals(false, this.shown(ClockCheck.ChannelId.SYNCHRONIZED));
		assertEquals(true, this.shown(ClockCheck.ChannelId.NOT_SYNCHRONIZED));
	}
}
