package io.eneros.edge.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class SetpointTest {

	private final Setpoint sut = new Setpoint("ess0/SetActivePower");
	private int second;

	/** One control cycle. */
	private Optional<String> cycle(Object value) {
		this.sut.accept(value);
		return this.sut.update(TimeUnit.SECONDS.toNanos(this.second++));
	}

	private static Optional<String> text(String text) {
		return Optional.of("ess0/SetActivePower " + text);
	}

	@Test
	void aNumberThatChangesInEveryCycleGetsOneEntryAMinute() {
		assertEquals(text("is set to 1000"), this.cycle(1000));
		for (var i = 1; i < 60; i++) {
			assertEquals(Optional.empty(), this.cycle(1000 + i));
		}
		assertEquals(text("is set to 500. Since the last entry: 500 to 1059"), this.cycle(500));
	}

	@Test
	void aNumberThatStaysTheSameGetsNoOtherEntry() {
		assertEquals(text("is set to 1000"), this.cycle(1000));
		for (var i = 0; i < 300; i++) {
			assertEquals(Optional.empty(), this.cycle(1000));
		}
		assertEquals(text("is set to 2000. Since the last entry: 1000 to 2000"), this.cycle(2000));
	}

	@Test
	void aShortPeakIsNotLost() {
		this.cycle(1000);
		this.cycle(9000);
		for (var i = 2; i < 60; i++) {
			assertEquals(Optional.empty(), this.cycle(1000));
		}
		assertEquals(text("is set to 1000. Since the last entry: 1000 to 9000"), this.cycle(1000));
	}

	@Test
	void theEndOfASetpointIsLoggedWithItsLastValue() {
		this.cycle(1000);
		this.cycle(1200);
		for (var i = 0; i < 4; i++) {
			assertEquals(Optional.empty(), this.cycle(null));
		}
		assertEquals(text("is not written any more. Last value: 1200. Since the last entry: 1000 to 1200"),
				this.cycle(null));
		assertEquals(Optional.empty(), this.cycle(null));
		assertEquals(text("is set to 1200"), this.cycle(1200));
	}

	@Test
	void aSwitchGetsAnEntryForEachChange() {
		assertEquals(text("is set to true"), this.cycle(true));
		for (var i = 0; i < 20; i++) {
			assertEquals(Optional.empty(), this.cycle(null)); // a relay is written only once
		}
		assertEquals(Optional.empty(), this.cycle(true));
		assertEquals(text("is set to false (before: true)"), this.cycle(false));
	}
}
