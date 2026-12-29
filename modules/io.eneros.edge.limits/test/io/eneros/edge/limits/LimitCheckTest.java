package io.eneros.edge.limits;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.eneros.edge.limits.api.HardwareLimits.PowerRange;
import io.eneros.edge.limits.api.LimitState;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.channel.WriteChannel;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.ess.test.DummyPower;
import io.openems.edge.pvinverter.test.DummyManagedSymmetricPvInverter;

class LimitCheckTest {

	private static final Address SOLAR = new Address("pvInverter0", "ActivePowerLimit");

	/** A limit with fixed settings, as another Component would hold it. */
	private abstract static class Fake implements Limit {
		private final String id;
		LimitState state;
		boolean isTargetMissing;

		private Fake(String id) {
			this.id = id;
		}

		@Override
		public String id() {
			return this.id;
		}

		@Override
		public void show(LimitState state, boolean isTargetMissing) {
			this.state = state;
			this.isTargetMissing = isTargetMissing;
		}
	}

	private static final class FakeBattery extends Fake implements Limit.OfBattery {
		private Values values = new Values("ess0", 3000, 3000, 10, 90);

		private FakeBattery() {
			super("limitBattery0");
		}

		@Override
		public Values values() {
			return this.values;
		}
	}

	private static final class FakeSetpoint extends Fake implements Limit.OfSetpoint {
		private Values values = new Values(SOLAR, 1000, 8000);

		private FakeSetpoint() {
			super("limitSetpoint0");
		}

		@Override
		public Values values() {
			return this.values;
		}
	}

	private static final class FakeTrip extends Fake implements Limit.OfTrip {
		private FakeTrip() {
			super("limitTrip0");
		}

		@Override
		public Values values() {
			return new Values(Set.of(new Address("pvInverter0", "ActivePower")), Set.of(SOLAR), Set.of("ess0"));
		}
	}

	@TempDir
	private Path folder;
	private long now = TimeUnit.HOURS.toNanos(1);
	private Quality quality = Quality.VALID;
	private String asked;
	private final LimitCheck sut = new LimitCheck(() -> this.now);
	private final DummyManagedSymmetricEss ess = new DummyManagedSymmetricEss("ess0").setPower(new DummyPower(10000))
			.withSoc(50);
	private final DummyManagedSymmetricPvInverter inverter = new DummyManagedSymmetricPvInverter("pvInverter0");
	/** What the driver of the inverter gets. */
	private final List<Object> driver = new ArrayList<>();

	private static void read(OpenemsComponent component, String channel, Object value) {
		component._channel(channel).setNextValue(value);
		component._channel(channel).nextProcessImage();
	}

	private WriteChannel<?> powerLimit() {
		return (WriteChannel<?>) this.inverter._channel("ActivePowerLimit");
	}

	private void ask(int watt) {
		assertDoesNotThrow(() -> this.powerLimit().setNextWriteValueFromObject(watt));
	}

	@BeforeEach
	void before() {
		this.powerLimit().onSetNextWrite(this.driver::add);
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				LimitCheckTest.this.asked = channel.toString();
				return Optional.ofNullable(LimitCheckTest.this.quality);
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.of(true);
			}
		};
		this.sut.open(new TripStore(this.folder));
		this.sut.bindDevice(this.ess);
		this.sut.bindDevice(this.inverter);
	}

	private void cycle() {
		this.sut.beforeControllers();
		this.sut.afterControllers();
	}

	// ---- setpoints ----

	@Test
	void theDriverNeverGetsAValueOutsideTheLimits() {
		this.sut.bindLimit(new FakeSetpoint());
		this.ask(9000);
		this.ask(500);
		this.ask(5000);
		assertEquals(List.of(8000, 1000, 5000), this.driver);
		assertEquals(5000, this.powerLimit().getNextWriteValue().get());
	}

	@Test
	void aCallbackThatTheDriverAddsLaterIsGuardedToo() {
		this.sut.bindLimit(new FakeSetpoint());
		final var later = new ArrayList<Object>();
		this.powerLimit().onSetNextWrite(later::add);
		this.cycle();
		later.clear();
		this.ask(9000);
		assertEquals(List.of(8000), later);
	}

	@Test
	void theLimitOfASolarInverterIsWrittenWithoutARequest() {
		this.sut.bindLimit(new FakeSetpoint());
		this.cycle();
		assertEquals(List.of(8000), this.driver);

		this.sut.beforeControllers();
		this.ask(5000);
		this.sut.afterControllers();
		assertEquals(List.of(8000, 5000), this.driver);
	}

	@Test
	void aRangeThatMakesNoSenseWritesNothing() {
		final var limit = new FakeSetpoint();
		limit.values = new Limit.OfSetpoint.Values(SOLAR, 8000, 1000);
		this.sut.bindLimit(limit);
		this.ask(5000);
		assertEquals(1, this.driver.size());
		assertEquals(null, this.driver.get(0));
	}

	@Test
	void aLimitThatIsRemovedGivesTheChannelBack() {
		final var limit = new FakeSetpoint();
		this.sut.bindLimit(limit);
		this.sut.unbindLimit(limit);
		this.cycle();
		this.ask(9000);
		assertEquals(List.of(9000), this.driver);
	}

	// ---- batteries ----

	private void assertPower(int min, int max) {
		this.cycle();
		assertEquals(Optional.of(new PowerRange(min, max)), this.sut.powerOf("ess0"));
	}

	@Test
	void keepsThePowerAndTheStateOfCharge() {
		assertEquals(Optional.empty(), this.sut.powerOf("ess0"));
		this.sut.bindLimit(new FakeBattery());
		this.assertPower(-3000, 3000);
		this.ess.withSoc(10);
		this.assertPower(-3000, 0);
		this.ess.withSoc(90);
		this.assertPower(0, 3000);
	}

	@Test
	void aBatteryWithoutAValidStateOfChargeIsHeldAtZero() {
		final var limit = new FakeBattery();
		this.sut.bindLimit(limit);
		for (var q : Quality.values()) {
			this.quality = q;
			this.assertPower(q == Quality.VALID ? -3000 : 0, q == Quality.VALID ? 3000 : 0);
		}
		this.quality = null;
		this.assertPower(0, 0);
		this.quality = Quality.VALID;
		this.ess.withSoc(null);
		this.assertPower(0, 0);
		this.cycle();
		assertEquals(LimitState.BLOCKED, limit.state);
		assertEquals(Optional.of(LimitState.BLOCKED), this.sut.stateOf("ess0"));
	}

	@Test
	void usesTheStateOfChargeOfTheBatteryItself() {
		this.sut.bindLimit(new FakeBattery());
		this.cycle();
		assertEquals("ess0/Soc", this.asked);

		final var settings = new java.util.Hashtable<String, Object>();
		settings.put("battery.id", "battery0");
		final var combined = new DummyManagedSymmetricEss("ess0") {
			@Override
			public org.osgi.service.component.ComponentContext getComponentContext() {
				return new io.openems.edge.common.test.DummyComponentContext(settings);
			}
		};
		combined.setPower(new DummyPower(10000)).withSoc(50);
		this.sut.bindDevice(combined);
		this.assertPower(-3000, 3000);
		assertEquals("battery0/Soc", this.asked);
	}

	@Test
	void theLimitFitsTheStepsOfTheBattery() {
		final var limit = new FakeBattery();
		limit.values = new Limit.OfBattery.Values("ess0", 3050, 2999, 10, 90);
		this.sut.bindLimit(limit);
		this.ess.withPowerPrecision(100);
		this.assertPower(-3000, 2900);
	}

	@Test
	void showsAMissingBattery() {
		final var limit = new FakeBattery();
		limit.values = new Limit.OfBattery.Values("ess7", 1, 1, 10, 90);
		this.sut.bindLimit(limit);
		this.cycle();
		assertTrue(limit.isTargetMissing);
	}

	// ---- trips ----

	private void trip(boolean isOn) {
		read(this.inverter, "ActivePower", isOn ? 1 : 0);
	}

	private String refused(String reason) {
		return assertThrows(OpenemsException.class, () -> this.sut.release("a: A", "limitTrip0", reason)).getMessage();
	}

	@Test
	void anAssetStaysStoppedUntilItIsResetAndReleased() throws Exception {
		final var limit = new FakeTrip();
		this.sut.bindLimit(limit);
		this.sut.bindLimit(new FakeBattery());
		this.trip(false);
		this.assertPower(-3000, 3000);
		assertEquals("No trip of limitTrip0 waits for a release", this.refused("ok"));

		this.trip(true);
		this.assertPower(0, 0);
		this.driver.clear();
		this.ask(5000);
		assertEquals(null, this.driver.get(0));
		this.cycle();
		assertEquals(LimitState.TRIPPED, limit.state);
		assertTrue(this.refused("repaired").contains("still shows the trip"));

		this.trip(false);
		this.assertPower(0, 0);
		assertTrue(this.refused(" ").contains("reason"));
		this.quality = Quality.COMMUNICATION_FAILED;
		assertTrue(this.refused("repaired").contains("cannot be read"));
		this.quality = Quality.VALID;
		this.sut.release("a: A", "limitTrip0", "repaired");
		this.assertPower(-3000, 3000);
		this.driver.clear();
		this.ask(5000);
		assertEquals(List.of(5000), this.driver);
	}

	private LimitCheck restart() {
		final var result = new LimitCheck(() -> this.now);
		result.quality = this.sut.quality;
		result.bindLimit(new FakeTrip());
		result.bindDevice(this.ess);
		result.open(new TripStore(this.folder));
		return result;
	}

	private static Optional<PowerRange> powerAfterCycle(LimitCheck check) {
		check.beforeControllers();
		return check.powerOf("ess0");
	}

	private static final Optional<PowerRange> ZERO = Optional.of(new PowerRange(0, 0));

	@Test
	void aTripSurvivesARestart() throws Exception {
		assertEquals(Optional.empty(), powerAfterCycle(this.restart()));
		this.sut.bindLimit(new FakeTrip());
		this.trip(true);
		this.cycle();
		this.trip(false);
		assertEquals(ZERO, powerAfterCycle(this.restart()));
		this.sut.release("a: A", "limitTrip0", "repaired");
		assertEquals(Optional.empty(), powerAfterCycle(this.restart()));
	}

	@Test
	void aDamagedStoreStopsEveryAssetWithATripLimit() throws Exception {
		Files.writeString(this.folder.resolve("trips.json"), "{\"trips\":{\"a");
		assertEquals(ZERO, powerAfterCycle(this.restart()));
	}

	// ---- switches ----

	@Test
	void aSwitchKeepsItsMinimumTime() {
		final var s = new Switch(0);
		final var second = TimeUnit.SECONDS.toNanos(1);
		assertEquals(false, s.allows(true, 20, 100 * second)); // the state is not known yet
		s.read(false, 0);
		assertEquals(false, s.allows(true, 20, 19 * second)); // also after a start
		assertEquals(true, s.allows(false, 20, 19 * second));
		assertEquals(true, s.allows(true, 20, 20 * second));
		// not read back yet: a repeat is allowed, the opposite is not
		assertEquals(true, s.allows(true, 20, 21 * second));
		assertEquals(false, s.allows(false, 20, 21 * second));
		s.read(true, 22 * second);
		assertEquals(true, s.allows(false, 20, 40 * second)); // counts from the command
		s.read(false, 41 * second);
		s.read(true, 50 * second); // switched by hand
		assertEquals(false, s.allows(false, 20, 69 * second));
		assertEquals(true, s.allows(false, 20, 70 * second));
	}
}
