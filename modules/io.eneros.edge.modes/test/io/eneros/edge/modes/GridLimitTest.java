package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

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

class GridLimitTest {

	private static final int ANY_CHARGE = Request.PowerRange.NO_LOWER;
	private static final int ANY_DISCHARGE = Request.PowerRange.NO_UPPER;
	private static final int NONE = GridLimit.NO_LIMIT;

	private record Settings(Mode mode, int importLimit, int exportLimit) implements GridLimitConfig {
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
		public int warningDelay() {
			return 60;
		}

		@Override
		public int manualMinPower() {
			return -500;
		}

		@Override
		public int manualMaxPower() {
			return 700;
		}

		@Override
		public String webconsole_configurationFactory_nameHint() {
			return "";
		}

		@Override
		public Class<? extends Annotation> annotationType() {
			return GridLimitConfig.class;
		}
	}

	private long seconds = 1000;
	private final GridLimit sut = new GridLimit(() -> TimeUnit.SECONDS.toNanos(this.seconds));
	private final DummyManagedSymmetricEss battery = new DummyManagedSymmetricEss("ess0");
	private final DummyElectricityMeter meter = new DummyElectricityMeter("meter0");
	private UtilityGrid.State grid = UtilityGrid.State.usable(this.meter);
	private List<Request> requests;
	private boolean isBatteryValid = true;

	@BeforeEach
	void before() throws Exception {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.battery);
		this.sut.setpointRequests = (_, requests) -> this.requests = requests;
		this.sut.utilityGrid = () -> this.grid;
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				return GridLimitTest.this.isBatteryValid ? Optional.of(Quality.VALID) : Optional.empty();
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.empty();
			}
		};
		this.sut.activate(null, new Settings(Mode.AUTOMATIC, 5000, 1000));
		this.battery.withGridMode(GridMode.ON_GRID);
		this.values(0, 0);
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

	private void set(Mode mode, int importLimit, int exportLimit) {
		this.sut.modified(null, new Settings(mode, importLimit, exportLimit));
	}

	private void assertRange(int lower, int upper, String reason) throws Exception {
		this.sut.run();
		assertEquals(List.of(new Request.PowerRange("ess0", lower, upper)), this.requests);
		assertEquals(reason, this.reason());
	}

	private void assertNothing(String reason) throws Exception {
		this.sut.run();
		assertEquals(List.of(), this.requests);
		assertEquals(reason, this.reason());
	}

	private Object reason() {
		return this.sut._channel("Reason").getNextValue().get();
	}

	private void assertWarning(boolean expected) throws Exception {
		this.sut.run();
		assertEquals(expected, this.sut.channel(GridLimit.ChannelId.LIMIT_EXCEEDED).getNextValue().get());
	}

	@Test
	void keepsTheGridWithinItsLimits() throws Exception {
		this.values(3000, 0);
		this.assertRange(-2000, 4000, "The site is within its limits");
		this.values(8000, 0);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		this.values(-6000, 1000);
		this.assertRange(-10000, -4000, "The export limit needs the battery to charge");
	}

	@Test
	void eachLimitCanBeLeftOut() throws Exception {
		this.set(Mode.AUTOMATIC, 5000, NONE);
		this.values(8000, 0);
		this.assertRange(3000, ANY_DISCHARGE, "The import limit needs the battery to discharge");
		this.set(Mode.AUTOMATIC, NONE, 0);
		this.values(-2000, 0);
		this.assertRange(ANY_CHARGE, -2000, "The export limit needs the battery to charge");
		this.set(Mode.AUTOMATIC, NONE, NONE);
		this.assertNothing("No limit is set");
	}

	@Test
	void aRepeatedMeterValueDoesNotCount() throws Exception {
		this.values(8000, 0);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		this.values(8000, 3000); // the meter has not measured again
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		this.values(5000, 3000);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		this.values(4000, 3000);
		this.assertRange(2000, 8000, "The import limit needs the battery to discharge");
	}

	@Test
	void waitsForNewValuesOfBoth() throws Exception {
		this.values(8000, 0);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		arrive(this.meter.getActivePowerChannel(), 5000);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
		arrive(this.battery.getActivePowerChannel(), 3000);
		this.assertRange(3000, 9000, "The import limit needs the battery to discharge");
	}

	@Test
	void doesNotChargeWhileValuesAreMissing() throws Exception {
		this.assertRange(0, ANY_DISCHARGE, "Waiting for new values. No charging");
		this.values(3000, 0);
		this.assertRange(-2000, 4000, "The site is within its limits");
		this.isBatteryValid = false;
		this.assertRange(0, ANY_DISCHARGE, "The battery sends no valid power. No charging");
		this.isBatteryValid = true;
		this.assertRange(0, ANY_DISCHARGE, "Waiting for new values. No charging");
		this.grid = UtilityGrid.State.unknown("The utility grid meter sends no valid power");
		this.assertRange(0, ANY_DISCHARGE, "The utility grid meter sends no valid power. No charging");
		this.set(Mode.AUTOMATIC, NONE, 1000);
		this.assertNothing("The utility grid meter sends no valid power");
	}

	@Test
	void doesNotApplyWithoutAGrid() throws Exception {
		this.values(8000, 0);
		this.grid = UtilityGrid.State.absent("The utility grid has no voltage");
		this.assertNothing("The utility grid has no voltage");
		this.grid = UtilityGrid.State.unknown("The utility grid meter sends no valid power");
		for (var mode : List.of(GridMode.OFF_GRID, GridMode.OFF_GRID_GENSET)) {
			this.battery.withGridMode(mode);
			this.assertNothing("The site is off-grid");
		}
	}

	@Test
	void warnsWhenALimitIsExceededForSomeTime() throws Exception {
		this.values(9000, 0);
		this.assertWarning(false);
		this.seconds += 59;
		this.assertWarning(false);
		this.seconds += 1;
		this.assertWarning(true);
		this.values(5000 + GridLimit.TOLERANCE, 0);
		this.assertWarning(false);
		this.values(-1000 - GridLimit.TOLERANCE - 1, 0);
		this.assertWarning(false);
		this.seconds += 60;
		this.assertWarning(true);
		this.set(Mode.OFF, 5000, 1000);
		this.assertWarning(false);
	}

	@Test
	void aShortPeakGivesNoWarning() throws Exception {
		this.values(9000, 0);
		this.assertWarning(false);
		this.seconds += 40;
		this.values(4000, 0);
		this.assertWarning(false);
		this.values(9000, 0);
		this.seconds += 40;
		this.assertWarning(false);
	}

	@Test
	void theWarningEndsWhenTheGridIsAbsent() throws Exception {
		this.values(9000, 0);
		this.sut.run();
		this.seconds += 60;
		this.assertWarning(true);
		this.grid = UtilityGrid.State.absent("The utility grid has no voltage");
		this.assertWarning(false);
	}

	@Test
	void hasAManualMode() throws Exception {
		this.set(Mode.MANUAL, 5000, 1000);
		this.assertRange(-500, 700, "Fixed range of the settings");
		this.set(Mode.OFF, 5000, 1000);
		this.assertNothing("The Controller is off");
	}
}
