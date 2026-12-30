package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.annotation.Annotation;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.eneros.edge.clock.api.ClockState;
import io.eneros.edge.clock.api.ClockStatus;
import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.meta.Meta;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.meter.test.DummyElectricityMeter;

class TimeOfUseTest {

	private static final String CHARGE = "MON-SUN 22:00-06:00 CHARGE 3000 W 80 %";
	private static final String HOLD = "MON-SUN 18:00-22:00 HOLD";
	private static final Request CHARGES = new Request.PowerRange("ess0", Request.PowerRange.NO_LOWER, -3000);
	private static final Request HOLDS = new Request.PowerRange("ess0", Request.PowerRange.NO_LOWER, 0);

	private record Settings(Mode mode, int maxClockError, String... periods) implements TimeOfUseConfig {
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
		public int targetDistance() {
			return 3;
		}

		@Override
		public int manualPower() {
			return -700;
		}

		@Override
		public String webconsole_configurationFactory_nameHint() {
			return "";
		}

		@Override
		public Class<? extends Annotation> annotationType() {
			return TimeOfUseConfig.class;
		}
	}

	private Instant now;
	private ZoneId timezone = ZoneId.of("Africa/Nairobi");
	private ClockStatus clock = new ClockStatus(ClockState.SYNCHRONIZED, Optional.of(Duration.ZERO), Optional.empty());
	private final DummyManagedSymmetricEss battery = new DummyManagedSymmetricEss("ess0");
	private UtilityGrid.State grid = UtilityGrid.State.usable(new DummyElectricityMeter("meter0"));
	private boolean isBatteryValid = true;
	private List<Request> requests;
	private final TimeOfUse sut = new TimeOfUse(new Clock() {
		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return TimeOfUseTest.this.now;
		}
	});

	@BeforeEach
	void before() throws Exception {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.battery);
		this.sut.setpointRequests = (_, requests) -> this.requests = requests;
		this.sut.utilityGrid = () -> this.grid;
		this.sut.edgeClock = () -> this.clock;
		this.sut.meta = (Meta) Proxy.newProxyInstance(Meta.class.getClassLoader(), new Class<?>[] { Meta.class },
				(_, method, _) -> {
					if (method.getName().equals("getTimezone")) {
						return this.timezone;
					}
					throw new UnsupportedOperationException(method.getName());
				});
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				return TimeOfUseTest.this.isBatteryValid ? Optional.of(Quality.VALID) : Optional.empty();
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.empty();
			}
		};
		this.sut.activate(null, new Settings(Mode.AUTOMATIC, 60, CHARGE, HOLD));
		this.battery.withGridMode(GridMode.ON_GRID).withSoc(50);
		this.siteTime("23:00");
	}

	private void siteTime(String time) {
		this.now = LocalDateTime.parse("2027-01-05T" + time).atZone(ZoneId.of("Africa/Nairobi")).toInstant();
	}

	private void set(Mode mode, int maxClockError, String... periods) {
		this.sut.modified(null, new Settings(mode, maxClockError, periods));
	}

	private void assertRequest(Request request, String period, String reason) throws Exception {
		this.sut.run();
		assertEquals(request == null ? List.of() : List.of(request), this.requests);
		assertEquals(reason, this.sut._channel("Reason").getNextValue().get());
		assertEquals(period, this.sut.channel(TimeOfUse.ChannelId.ACTIVE_PERIOD).getNextValue().get());
	}

	private void assertClock(ClockState state, Duration error, boolean runs) throws Exception {
		this.clock = new ClockStatus(state, Optional.ofNullable(error), Optional.empty());
		this.assertRequest(runs ? CHARGES : null, runs ? CHARGE : "",
				runs ? "Charges for the schedule" : "The clock is not synchronized");
	}

	@Test
	void followsTheScheduleInSiteTime() throws Exception {
		this.siteTime("17:59:59");
		this.assertRequest(null, "", "No period is active");
		this.siteTime("18:00:00");
		this.assertRequest(HOLDS, HOLD, "Keeps the energy in the battery");
		this.siteTime("22:00:00");
		this.assertRequest(CHARGES, CHARGE, "Charges for the schedule");
		this.timezone = ZoneId.of("Europe/Berlin"); // 20:00 there
		this.assertRequest(HOLDS, HOLD, "Keeps the energy in the battery");
		this.timezone = null;
		this.assertRequest(null, "", "The timezone of the site is not set");
	}

	@Test
	void holdsAfterTheTargetIsReached() throws Exception {
		final var reached = "The target is reached. Keeps the energy in the battery";
		this.battery.withSoc(80);
		this.assertRequest(HOLDS, CHARGE, reached);
		this.battery.withSoc(78);
		this.assertRequest(HOLDS, CHARGE, reached);
		this.battery.withSoc(77);
		this.assertRequest(CHARGES, CHARGE, "Charges for the schedule");
		this.battery.withSoc(79);
		this.assertRequest(CHARGES, CHARGE, "Charges for the schedule");
	}

	@Test
	void eachPeriodLooksForItsTargetAnew() throws Exception {
		this.battery.withSoc(80);
		this.sut.run();
		this.siteTime("12:00");
		this.sut.run();
		this.siteTime("22:00");
		this.battery.withSoc(78);
		this.assertRequest(CHARGES, CHARGE, "Charges for the schedule");
	}

	@Test
	void runsWithASmallClockError() throws Exception {
		this.assertClock(ClockState.NOT_SYNCHRONIZED, Duration.ofSeconds(60), true);
		this.assertClock(ClockState.NOT_SYNCHRONIZED, Duration.ofMillis(60_001), false);
		this.assertClock(ClockState.NOT_SYNCHRONIZED, null, false);
		this.assertClock(ClockState.UNKNOWN, null, false);
		this.assertClock(ClockState.SYNCHRONIZED, Duration.ZERO, true);
		this.set(Mode.AUTOMATIC, 5, CHARGE);
		this.assertClock(ClockState.NOT_SYNCHRONIZED, Duration.ofSeconds(6), false);
		this.set(Mode.AUTOMATIC, 0, CHARGE); // not valid, so the default counts
		this.assertClock(ClockState.NOT_SYNCHRONIZED, Duration.ofSeconds(6), true);
		this.sut.edgeClock = null;
		this.assertRequest(null, "", "The clock is not synchronized");
	}

	@Test
	void requestsNothingWithoutAUsableGrid() throws Exception {
		this.grid = UtilityGrid.State.absent("The utility grid has no voltage");
		this.assertRequest(null, CHARGE, "The utility grid has no voltage");
		this.siteTime("19:00");
		this.assertRequest(null, HOLD, "The utility grid has no voltage");
		this.grid = UtilityGrid.State.usable(new DummyElectricityMeter("meter0"));
		for (var mode : List.of(GridMode.OFF_GRID, GridMode.OFF_GRID_GENSET)) {
			this.battery.withGridMode(mode);
			this.assertRequest(null, HOLD, "The site is off-grid");
		}
	}

	@Test
	void chargesOnlyWithAValidStateOfCharge() throws Exception {
		this.isBatteryValid = false;
		this.assertRequest(null, CHARGE, "The battery sends no valid state of charge");
		this.siteTime("19:00");
		this.assertRequest(HOLDS, HOLD, "Keeps the energy in the battery");
	}

	@Test
	void doesNotRunAScheduleThatIsNotValid() throws Exception {
		this.set(Mode.AUTOMATIC, 60, CHARGE, "nonsense");
		this.assertRequest(null, "", "The schedule holds a period that is not valid: number 2");
		this.assertWarning(true);
		this.set(Mode.AUTOMATIC, 60, CHARGE, CHARGE);
		this.assertRequest(null, "", "The schedule holds periods that overlap: number 1 and 2");
		this.set(Mode.AUTOMATIC, 60);
		this.assertRequest(null, "", "The schedule holds no period");
		this.set(Mode.OFF, 60);
		this.assertWarning(false);
		this.set(Mode.AUTOMATIC, 60, CHARGE);
		this.assertRequest(CHARGES, CHARGE, "Charges for the schedule");
		this.assertWarning(false);
	}

	private void assertWarning(boolean expected) {
		assertEquals(expected, this.sut.channel(TimeOfUse.ChannelId.SCHEDULE_NOT_VALID).getNextValue().get());
	}

	@Test
	void hasAManualMode() throws Exception {
		this.sut.run();
		this.set(Mode.MANUAL, 60, CHARGE);
		this.assertRequest(new Request.Power("ess0", -700, false), "", "Fixed power of the settings");
		this.set(Mode.OFF, 60, CHARGE);
		this.assertRequest(null, "", "The Controller is off");
	}
}
