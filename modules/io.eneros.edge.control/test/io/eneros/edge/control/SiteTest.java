package io.eneros.edge.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.annotation.Annotation;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.MeterType;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.meter.test.DummyElectricityMeter;

class SiteTest {

	private record Settings(GridConnection gridConnection, String gridMeter_id, int minGridVoltage, String generatorMeter_id)
			implements SiteConfig {
		@Override
		public String id() {
			return Site.ID;
		}

		@Override
		public String webconsole_configurationFactory_nameHint() {
			return "";
		}

		@Override
		public Class<? extends Annotation> annotationType() {
			return SiteConfig.class;
		}
	}

	private static final class NoMeter extends AbstractOpenemsComponent implements OpenemsComponent {
		private NoMeter() {
			super(OpenemsComponent.ChannelId.values());
			super.activate(null, "ess0", "", true);
		}
	}

	private final Site sut = new Site();
	private final DummyElectricityMeter grid = new DummyElectricityMeter("meter0").withMeterType(MeterType.GRID)
			.withActivePower(500).withVoltage(230_000);
	private final DummyElectricityMeter generator = new DummyElectricityMeter("meter1")
			.withMeterType(MeterType.GRID_GENSET);
	private Quality quality = Quality.VALID;
	private Quality generatorQuality = Quality.VALID;

	@BeforeEach
	void before() {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.grid).addComponent(new NoMeter())
				.addComponent(this.generator);
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				return Optional.ofNullable(channel.getComponentId().equals("meter1") ? SiteTest.this.generatorQuality
						: SiteTest.this.quality);
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.empty();
			}
		};
	}

	private void set(GridConnection connection, String meter, int voltage) {
		this.sut.apply(new Settings(connection, meter, voltage, ""));
	}

	private void setGenerator(String generator) {
		this.sut.apply(new Settings(GridConnection.YES, "meter0", 180, generator));
	}

	private void assertReason(String expected) {
		this.sut.update();
		assertEquals(expected, this.sut.state().reason());
		assertEquals(expected.isEmpty(), this.sut.state().isUsable());
	}

	private Object warning() {
		return this.sut.channel(Site.ChannelId.SETTINGS_NOT_VALID).getNextValue().get();
	}

	@Test
	void givesTheUtilityGridMeter() {
		this.set(GridConnection.YES, "meter0", 180);
		this.assertReason("");
		assertSame(this.grid, this.sut.state().meter());
	}

	@Test
	void namesWhatIsWrongWithTheSettings() {
		this.set(GridConnection.NOT_SET, "meter0", 180);
		this.assertReason("The grid connection of the site is not set");
		this.set(GridConnection.YES, "", 180);
		this.assertReason("The utility grid meter is not set");
		this.set(GridConnection.YES, "meter9", 180);
		this.assertReason("The utility grid meter meter9 does not run");
		this.set(GridConnection.YES, "ess0", 180);
		this.assertReason("ess0 is set as the utility grid meter, but it is not a meter");
		this.set(GridConnection.YES, "meter1", 180);
		this.assertReason("meter1 is set as the utility grid meter, but it is a generator meter");
	}

	@Test
	void warnsOnlyAfterSomeCyclesAndNotWithoutAGrid() {
		this.set(GridConnection.YES, "meter9", 180);
		for (var i = 1; i < Control.CYCLES_UNTIL_FAULT; i++) {
			this.sut.update();
			assertEquals(false, this.warning());
		}
		this.sut.update();
		assertEquals(true, this.warning());
		this.set(GridConnection.NO, "", 180);
		this.assertReason("The site has no grid connection");
		assertEquals(false, this.warning());
	}

	@Test
	void needsAValidPower() {
		this.set(GridConnection.YES, "meter0", 180);
		this.quality = Quality.STALE;
		this.assertReason("The utility grid meter sends no valid power");
		this.quality = null; // not known
		this.assertReason("The utility grid meter sends no valid power");
		this.quality = Quality.VALID;
		this.assertReason("");
	}

	@Test
	void aGridWithoutVoltageIsAbsent() {
		this.set(GridConnection.YES, "meter0", 180);
		this.grid.withVoltage(179_999);
		this.assertReason("The utility grid has no voltage");
		this.grid.withVoltage(180_000);
		this.assertReason("");
		this.grid.withVoltage(null);
		this.assertReason("The utility grid meter sends no voltage");
		this.set(GridConnection.YES, "meter0", 0);
		this.assertReason("");
	}

	@Test
	void tellsAnAbsentGridFromAnUnknownOne() {
		this.set(GridConnection.NO, "", 180);
		this.assertCondition(UtilityGrid.Condition.ABSENT);
		this.set(GridConnection.NOT_SET, "", 180);
		this.assertCondition(UtilityGrid.Condition.UNKNOWN);
		this.set(GridConnection.YES, "meter9", 180);
		this.assertCondition(UtilityGrid.Condition.UNKNOWN);
		this.set(GridConnection.YES, "meter0", 180);
		this.assertCondition(UtilityGrid.Condition.USABLE);
		this.grid.withVoltage(0);
		this.assertCondition(UtilityGrid.Condition.ABSENT);
		this.grid.withVoltage(null);
		this.assertCondition(UtilityGrid.Condition.UNKNOWN);
		this.quality = Quality.STALE;
		this.assertCondition(UtilityGrid.Condition.UNKNOWN);
	}

	private void assertCondition(UtilityGrid.Condition expected) {
		this.sut.update();
		assertEquals(expected, this.sut.state().condition());
	}

	@Test
	void theGridIsAbsentWhileTheGeneratorSuppliesTheSite() {
		this.setGenerator("meter1");
		this.grid.withActivePower(0); // the voltage is back, but the transfer switch still waits
		this.generator.withActivePower(5000);
		this.assertReason("The site is on the generator");
		this.assertCondition(UtilityGrid.Condition.ABSENT);
		this.quality = Quality.STALE; // also if the utility grid meter has lost its supply
		this.assertCondition(UtilityGrid.Condition.ABSENT);
		this.quality = Quality.VALID;
		this.generator.withActivePower(100);
		this.assertReason("");
	}

	@Test
	void aGeneratorInParallelOrWithoutValuesDoesNotCount() {
		this.generator.withActivePower(5000);
		this.setGenerator("");
		this.assertReason("");
		this.setGenerator("meter1");
		this.generatorQuality = Quality.COMMUNICATION_FAILED; // its meter can be off with it
		this.assertReason("");
	}

	@Test
	void theGeneratorMeterMustBeOne() {
		for (var id : new String[] { "meter9", "ess0", "meter0" }) {
			this.setGenerator(id);
			this.assertReason(id + " is set as the generator meter, but no generator meter with this ID runs");
			this.assertCondition(UtilityGrid.Condition.UNKNOWN);
		}
	}
}
