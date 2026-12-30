package io.eneros.edge.control;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import io.eneros.edge.control.BatteryTarget.Range;
import io.eneros.edge.control.api.Outcome;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;

class BatteryTargetTest {

	record Fake(String id) implements Requester {
		@Override
		public void show(Outcome outcome) {
		}
	}

	/** Behaves like the power solver of OpenEMS: the limits only get closer. */
	private static final class FakeBattery implements BatteryTarget.Battery {
		private Range possible = new Range(-10000, 10000);
		private boolean isHeld;

		@Override
		public Range possible() {
			return this.possible;
		}

		@Override
		public boolean isHeld() {
			return this.isHeld;
		}

		@Override
		public void set(int watt, boolean isClosedLoop) {
			if (!this.possible.isFixed()) {
				this.possible = new Range(watt, watt);
			}
		}

		@Override
		public void limit(String by, int lower, int upper) {
			this.possible = new Range(Math.max(this.possible.min(), lower), Math.min(this.possible.max(), upper));
			assertTrue(this.possible.min() <= this.possible.max(), "OpenEMS would find no solution");
		}

		@Override
		public Integer setpoint() {
			return this.possible.fit(0);
		}
	}

	private final FakeBattery battery = new FakeBattery();
	private final BatteryTarget sut = new BatteryTarget(this.battery);

	private Entry power(String id, int watt) {
		return this.add(id, new Request.Power("ess0", watt, false));
	}

	private Entry range(String id, int lower, int upper) {
		return this.add(id, new Request.PowerRange("ess0", lower, upper));
	}

	private Entry add(String id, Request request) {
		final var entry = new Entry(new Fake(id), request);
		assertDoesNotThrow(() -> this.sut.add(entry));
		return entry;
	}

	@Test
	void theFirstPowerCounts() {
		final var a = this.power("a", 1000);
		final var b = this.power("b", 3000);
		assertEquals(1000, this.sut.effective());
		assertEquals(a, this.sut.active());
		assertNull(a.overriddenBy);
		assertEquals("a", b.overriddenBy);
	}

	@Test
	void aRangeLeavesRoom() {
		final var limit = this.range("limit", -2000, 10000);
		final var self = this.power("self", 3000);
		assertEquals(3000, this.sut.effective());
		assertEquals(self, this.sut.active());
		assertNull(limit.overriddenBy);
	}

	@Test
	void aRangeCutsARequestBelow() {
		final var limit = this.range("limit", -2000, 10000);
		final var tou = this.power("tou", -4000);
		final var self = this.power("self", 3000);
		assertEquals(-2000, this.sut.effective());
		assertEquals(limit, this.sut.active());
		assertEquals("limit", tou.overriddenBy);
		assertFalse(tou.isLimited);
		assertEquals("tou", self.overriddenBy);
	}

	@Test
	void aRangeCutsARangeBelow() {
		final var limit = this.range("limit", 2000, 8000);
		final var tou = this.range("tou", Request.PowerRange.NO_LOWER, -3000);
		assertEquals(2000, this.sut.effective());
		assertEquals(limit, this.sut.active());
		assertEquals("limit", tou.overriddenBy);
		final var self = this.power("self", 7000);
		assertEquals(2000, this.sut.effective());
		assertEquals(limit, this.sut.active());
		assertEquals("tou", self.overriddenBy);
		assertFalse(self.isLimited);
	}

	@Test
	void aRangeThatIsCutStillChargesAsFarAsPossible() {
		final var limit = this.range("limit", -1000, 5000);
		this.range("tou", Request.PowerRange.NO_LOWER, -3000);
		assertEquals(-1000, this.sut.effective());
		assertEquals(limit, this.sut.active());
		assertEquals("tou", this.power("self", 4000).overriddenBy);
		assertEquals(limit, this.sut.active());
	}

	@Test
	void aRangeLeavesRoomForMore() {
		this.range("limit", -9000, 5000);
		final var tou = this.range("tou", Request.PowerRange.NO_LOWER, -3000);
		assertEquals(tou, this.sut.active());
		final var self = this.power("self", -5000);
		assertEquals(-5000, this.sut.effective());
		assertEquals(self, this.sut.active());
		assertNull(tou.overriddenBy);
	}

	@Test
	void aRangeAloneMovesTheBattery() {
		this.range("wide", -5000, 5000);
		final var limit = this.range("limit", 3000, 10000);
		assertEquals(3000, this.sut.effective());
		assertEquals(limit, this.sut.active());
	}

	/** OpenEMS finds no solution for a cluster if only a range moves it away from 0 W. */
	@Test
	void aRangeAloneSetsOnePower() throws Exception {
		final var limit = this.range("limit", 3000, 10000);
		this.sut.afterControllers();
		assertEquals(new Range(3000, 3000), this.battery.possible);
		assertEquals(limit, this.sut.active());
		assertNull(limit.overriddenBy);
	}

	@Test
	void aRangeAroundZeroSetsNothing() throws Exception {
		this.range("limit", -2000, 10000);
		this.sut.afterControllers();
		assertEquals(new Range(-2000, 10000), this.battery.possible);
	}

	@Test
	void aRequestedPowerIsNotSetAgain() throws Exception {
		this.range("limit", 1000, 10000);
		this.power("self", 4000);
		this.sut.afterControllers();
		assertEquals(4000, this.sut.effective());
	}

	@Test
	void aRangeThatIsMetIsNotActive() {
		this.range("limit", -2000, 10000);
		assertEquals(0, this.sut.effective());
		assertNull(this.sut.active());
	}

	@Test
	void theHigherOfTwoContradictingRangesCounts() {
		final var a = this.range("a", 3000, 10000);
		final var b = this.range("b", -10000, 1000);
		assertEquals(3000, this.sut.effective());
		assertEquals(a, this.sut.active());
		assertEquals("a", b.overriddenBy);
	}

	@Test
	void aRangeBelowAPowerCannotChangeIt() {
		this.power("a", 3000);
		assertNull(this.range("met", 0, 5000).overriddenBy);
		assertEquals("a", this.range("notMet", 0, 1000).overriddenBy);
		assertEquals(3000, this.sut.effective());
	}

	@Test
	void theBatteryLimitsARequest() {
		final var a = this.power("a", 15000);
		assertEquals(10000, this.sut.effective());
		assertEquals(a, this.sut.active());
		assertTrue(a.isLimited);
		assertNull(a.overriddenBy);
	}

	@Test
	void theBatteryLimitsARange() {
		final var a = this.range("a", 12000, 20000);
		assertEquals(10000, this.sut.effective());
		assertEquals(a, this.sut.active());
		assertTrue(a.isLimited);
	}

	@Test
	void anotherControllerWasFirst() {
		this.battery.possible = new Range(1000, 1000);
		final var a = this.power("a", 3000);
		assertEquals(Entry.OTHER, a.overriddenBy);
		assertNull(this.sut.active());
	}

	@Test
	void anotherControllerCameBetween() {
		this.range("limit", -2000, 5000);
		this.battery.possible = new Range(1000, 1000);
		assertEquals(Entry.OTHER, this.power("a", 3000).overriddenBy);
	}

	@Test
	void aRangeOfOnePowerIsNotAnotherController() {
		this.range("limit", 2000, 2000);
		final var a = this.power("a", 2000);
		assertNull(a.overriddenBy);
		assertEquals("limit", this.sut.entries().get(0).by.id());
	}

	@Test
	void aHeldBatteryIsLimited() {
		this.battery.possible = new Range(0, 0);
		this.battery.isHeld = true;
		final var a = this.power("a", 3000);
		assertEquals(0, this.sut.effective());
		assertEquals(a, this.sut.active());
		assertTrue(a.isLimited);
	}

	@Test
	void aControllerCountsOncePerCycle() {
		final var a = new Fake("a");
		for (var i = 0; i < 2; i++) {
			assertDoesNotThrow(() -> this.sut.add(new Entry(a, new Request.Power("ess0", 1000, false))));
		}
		assertEquals(1, this.sut.entries().size());
		this.sut.startCycle();
		assertTrue(this.sut.entries().isEmpty());
		assertNull(this.sut.active());
	}
}
