package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.meter.test.DummyElectricityMeter;

class SelfConsumptionTest {

	private record Settings(Mode mode, int targetGridPower, int reserveSoc) implements SelfConsumptionConfig {
		@Override
		public String id() {
			return "ctrl0";
		}

		@Override
		public String alias() {
			return "";
		}

		@Override
		public boolean enabled() {
			return true;
		}

		@Override
		public String ess_id() {
			return "ess0";
		}

		@Override
		public int reserveDistance() {
			return 3;
		}

		@Override
		public int manualPower() {
			return 1200;
		}

		@Override
		public String webconsole_configurationFactory_nameHint() {
			return "";
		}

		@Override
		public Class<? extends Annotation> annotationType() {
			return SelfConsumptionConfig.class;
		}
	}

	private final SelfConsumption sut = new SelfConsumption();
	private final DummyManagedSymmetricEss battery = new DummyManagedSymmetricEss("ess0");
	private DummyElectricityMeter meter = new DummyElectricityMeter("meter0");
	private List<Request> requests;
	private String gridFault = "";
	private String invalid = "";

	@BeforeEach
	void before() throws Exception {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.battery);
		this.sut.setpointRequests = (_, requests) -> this.requests = requests;
		this.sut.utilityGrid = () -> this.gridFault.isEmpty() ? UtilityGrid.State.usable(this.meter)
				: UtilityGrid.State.absent(this.gridFault);
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				return channel.toString().equals(SelfConsumptionTest.this.invalid) ? Optional.empty()
						: Optional.of(Quality.VALID);
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.empty();
			}
		};
		this.sut.activate(null, new Settings(Mode.AUTOMATIC, 0, 20));
		this.battery.withSoc(60).withGridMode(GridMode.ON_GRID);
		this.sut.run(); // starts to watch the Channels
	}

	private static <T> void arrive(Channel<T> channel, T value) {
		channel.setNextValue(value);
		channel.nextProcessImage();
	}

	private void values(int grid, int battery) {
		arrive(this.meter.getActivePowerChannel(), grid);
		arrive(this.battery.getActivePowerChannel(), battery);
	}

	private void assertPower(int expected) throws Exception {
		this.sut.run();
		assertEquals(List.of(new Request.Power("ess0", expected, true)), this.requests);
	}

	private void assertNothing(String reason) throws Exception {
		this.sut.run();
		assertEquals(List.of(), this.requests);
		assertEquals(reason, this.sut._channel("Reason").getNextValue().get());
	}

	private void set(Mode mode, int target, int reserve) {
		this.sut.modified(null, new Settings(mode, target, reserve));
	}

	@Test
	void bringsTheGridToTheTarget() throws Exception {
		this.values(3000, 0);
		this.assertPower(3000);
		this.values(-1000, 500); // excess solar
		this.assertPower(-500);
		this.set(Mode.AUTOMATIC, 200, 20);
		this.assertPower(-700);
	}

	@Test
	void calculatesOnlyAfterNewValuesOfBoth() throws Exception {
		this.assertNothing("Waiting for new values");
		arrive(this.meter.getActivePowerChannel(), 3000);
		this.assertNothing("Waiting for new values");
		this.values(3000, 0);
		this.assertPower(3000);
		// The battery already delivers, but the meter has not been read again
		arrive(this.battery.getActivePowerChannel(), 3000);
		this.assertPower(3000);
		arrive(this.meter.getActivePowerChannel(), 0);
		this.assertPower(3000);
		this.values(0, 3000); // the same values again
		this.assertPower(3000);
	}

	@Test
	void aValueCountsOnlyWhenTheControllersCanReadIt() throws Exception {
		this.values(3000, 0);
		this.assertPower(3000);
		arrive(this.battery.getActivePowerChannel(), 1000);
		this.meter.getActivePowerChannel().setNextValue(1000);
		this.assertPower(3000);
		this.meter.getActivePowerChannel().nextProcessImage();
		this.assertPower(2000);
	}

	@Test
	void requestsNothingWithoutUsableValues() throws Exception {
		this.values(3000, 0);
		this.assertPower(3000);
		this.gridFault = "The utility grid has no voltage";
		this.assertNothing("The utility grid has no voltage");
		this.gridFault = "";
		this.assertNothing("Waiting for new values"); // the old ones do not count
		this.values(3000, 0);
		this.assertPower(3000);
		for (var channel : List.of("ess0/Soc", "ess0/ActivePower")) {
			this.invalid = channel;
			this.assertNothing("The battery sends no valid values");
		}
		this.invalid = "";
		for (var mode : List.of(GridMode.OFF_GRID, GridMode.OFF_GRID_GENSET)) {
			this.battery.withGridMode(mode);
			this.assertNothing("The site is off-grid");
		}
	}

	@Test
	void keepsTheReserve() throws Exception {
		this.battery.withSoc(20);
		this.values(3000, 0);
		this.assertNothing("The battery is at its reserve");
		this.values(-2000, 0);
		this.assertPower(-2000);
		this.battery.withSoc(22);
		this.values(3000, 0);
		this.assertNothing("The battery is at its reserve");
		this.battery.withSoc(23);
		this.assertPower(3000);
		this.battery.withSoc(21);
		this.assertPower(3000);
	}

	@Test
	void doesNotRunWithoutAReserve() throws Exception {
		this.set(Mode.AUTOMATIC, 0, SelfConsumption.NOT_SET);
		this.values(3000, 0);
		this.assertNothing("The reserve is not set");
	}

	@Test
	void hasAManualMode() throws Exception {
		this.set(Mode.MANUAL, 0, 20);
		this.sut.run();
		assertEquals(List.of(new Request.Power("ess0", 1200, false)), this.requests);
		this.set(Mode.OFF, 0, 20);
		this.assertNothing("The Controller is off");
	}

	@Test
	void followsAMeterThatStartsAgain() throws Exception {
		this.values(3000, 0);
		this.assertPower(3000);
		this.meter = new DummyElectricityMeter("meter0");
		this.assertPower(3000);
		this.values(1000, 0);
		this.assertPower(1000);
	}

	@Test
	void aFullReserveCanBeLeft() {
		final var reserve = new Reserve();
		assertTrue(reserve.isReached(98, 98, 3));
		assertTrue(reserve.isReached(99, 98, 3));
		assertFalse(reserve.isReached(100, 98, 3));
	}
}
