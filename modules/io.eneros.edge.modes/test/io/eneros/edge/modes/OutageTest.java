package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import io.eneros.edge.modes.Outage.Sign;

class OutageTest {

	private final Outage sut = new Outage();

	private Boolean at(long second, Sign sign) {
		return this.sut.update(sign, second, 5, 60);
	}

	@Test
	void aShortInterruptionDoesNotCount() {
		assertNull(this.at(0, Sign.UNKNOWN));
		assertNull(this.at(1, Sign.BACK));
		assertEquals(false, this.at(6, Sign.BACK));
		assertEquals(false, this.at(10, Sign.LOST));
		assertEquals(false, this.at(14, Sign.LOST));
		assertEquals(false, this.at(15, Sign.BACK));
		assertEquals(false, this.at(16, Sign.LOST));
		assertEquals(true, this.at(21, Sign.LOST));
	}

	@Test
	void theGridMustBeBackForSomeTime() {
		this.at(0, Sign.LOST);
		assertEquals(true, this.at(5, Sign.LOST));
		assertEquals(true, this.at(10, Sign.BACK));
		assertEquals(true, this.at(69, Sign.BACK));
		assertEquals(true, this.at(70, Sign.LOST));
		assertEquals(true, this.at(71, Sign.BACK));
		assertEquals(false, this.at(131, Sign.BACK));
	}

	@Test
	void anUnknownGridChangesNothing() {
		this.at(0, Sign.LOST);
		this.at(5, Sign.LOST);
		assertEquals(true, this.at(1000, Sign.UNKNOWN));
		this.at(1001, Sign.BACK);
		assertEquals(false, this.at(1061, Sign.BACK));
		assertEquals(false, this.at(9000, Sign.UNKNOWN));
	}
}
