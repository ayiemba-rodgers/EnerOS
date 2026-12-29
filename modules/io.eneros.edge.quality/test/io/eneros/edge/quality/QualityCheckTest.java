package io.eneros.edge.quality;

import static io.eneros.edge.quality.api.Quality.COMMUNICATION_FAILED;
import static io.eneros.edge.quality.api.Quality.INVALID;
import static io.eneros.edge.quality.api.Quality.STALE;
import static io.eneros.edge.quality.api.Quality.UNAVAILABLE;
import static io.eneros.edge.quality.api.Quality.VALID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.service.component.ComponentContext;

import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.AccessMode;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.MeterType;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.DummySum;
import io.openems.edge.common.sum.Sum;
import io.openems.edge.common.test.DummyComponentContext;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.meter.test.DummyElectricityMeter;

class QualityCheckTest {

	private long now = TimeUnit.HOURS.toNanos(1);
	private final QualityCheck sut = new QualityCheck(() -> this.now);
	private final DummyElectricityMeter grid = new DummyElectricityMeter("meter0").withMeterType(MeterType.GRID);
	private final DummyElectricityMeter pv = new DummyElectricityMeter("meter1").withMeterType(MeterType.PRODUCTION);
	private final DummyElectricityMeter pv2 = new DummyElectricityMeter("meter2").withMeterType(MeterType.PRODUCTION);
	private final DummySum sum = new DummySum();
	private final List<OpenemsComponent> components = new ArrayList<>();

	@BeforeEach
	void start() {
		for (var meter : List.of(this.grid, this.pv, this.pv2)) {
			for (var channel : List.of("ActivePower", "Frequency", "ActiveProductionEnergy")) {
				meter._channel(channel).setMetaInfo("register of " + channel);
			}
		}
		this.components.addAll(List.of(this.grid, this.pv, this.pv2, this.sum));
		this.sut.use(new Thresholds(new String[0], new String[0]));
		this.sut.update(this.components);
	}

	private void wait(int seconds) {
		this.now += TimeUnit.SECONDS.toNanos(seconds);
	}

	private static void set(OpenemsComponent component, String channel, Object value) {
		component._channel(channel).setNextValue(value);
		component._channel(channel).nextProcessImage();
	}

	private static void answer(OpenemsComponent component) {
		set(component, "ActivePower", 1000);
		set(component, "Frequency", 50000);
		set(component, "ActiveProductionEnergy", 5000L);
	}

	private void allAnswer() {
		List.of(this.grid, this.pv, this.pv2).forEach(QualityCheckTest::answer);
	}

	private void assertQuality(Quality expected, String address) throws Exception {
		assertEquals(Optional.ofNullable(expected), this.sut.of(ChannelAddress.fromString(address)), address);
	}

	@Test
	void everyValueOfASilentDeviceFails() throws Exception {
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActivePower");
		this.allAnswer();
		this.wait(5);
		this.assertQuality(VALID, "meter1/ActivePower");
		this.wait(1);
		// OpenEMS still holds the last values
		assertEquals(1000, this.pv._channel("ActivePower").value().get());
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActivePower");
		this.assertQuality(COMMUNICATION_FAILED, "meter1/Frequency");
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActiveProductionEnergy");
		assertEquals(Optional.of(false), this.sut.isReachable("meter1"));

		answer(this.pv);
		this.assertQuality(VALID, "meter1/ActiveProductionEnergy");
		assertEquals(Optional.of(true), this.sut.isReachable("meter1"));
	}

	@Test
	void aFailedReadIsNoticedBeforeTheTimeLimit() throws Exception {
		this.allAnswer();
		this.wait(1);
		set(this.pv, "ActivePower", null);
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActivePower");
	}

	@Test
	void anUnusableValueOfADeviceThatAnswersIsInvalid() throws Exception {
		this.allAnswer();
		this.wait(1);
		set(this.pv, "ActivePower", 1000);
		set(this.pv, "Frequency", null);
		this.assertQuality(VALID, "meter1/ActivePower");
		this.assertQuality(INVALID, "meter1/Frequency");
		set(this.pv, "Frequency", 50000);
		this.assertQuality(VALID, "meter1/Frequency");
	}

	@Test
	void aValueThatIsNotReadAgainBecomesStale() throws Exception {
		this.allAnswer();
		for (var i = 0; i < 60; i++) {
			this.wait(1);
			set(this.pv, "Frequency", 50000);
		}
		this.assertQuality(STALE, "meter1/ActivePower");
		this.assertQuality(VALID, "meter1/ActiveProductionEnergy");
		this.wait(1);
		set(this.pv, "Frequency", 50000);
		this.assertQuality(STALE, "meter1/ActiveProductionEnergy");
	}

	@Test
	void anEnergyValueThatOpenemsKeepsDoesNotStayValid() throws Exception {
		this.allAnswer();
		for (var i = 0; i < 61; i++) {
			this.wait(1);
			set(this.pv, "ActivePower", 1000);
			set(this.pv, "ActiveProductionEnergy", null);
		}
		assertEquals(5000L, this.pv._channel("ActiveProductionEnergy").value().get());
		this.assertQuality(STALE, "meter1/ActiveProductionEnergy");
	}

	@Test
	void aChannelThatTheDeviceDoesNotOfferIsUnavailable() throws Exception {
		set(this.pv, "ActivePower", 1000);
		this.assertQuality(UNAVAILABLE, "meter1/Frequency");
		this.assertQuality(UNAVAILABLE, "meter1/Voltage");
	}

	@Test
	void aCalculatedValueFollowsItsDevice() throws Exception {
		this.allAnswer();
		set(this.pv, "Current", 4000);
		this.assertQuality(VALID, "meter1/Current");
		this.wait(6);
		set(this.pv, "Current", 4000);
		this.assertQuality(COMMUNICATION_FAILED, "meter1/Current");
	}

	@Test
	void aTotalIsAsGoodAsItsWorstSource() throws Exception {
		this.allAnswer();
		this.assertQuality(VALID, "_sum/ProductionActivePower");
		this.assertQuality(VALID, "_sum/ProductionActiveEnergy");
		this.assertQuality(VALID, "_sum/ConsumptionActivePower");
		this.assertQuality(UNAVAILABLE, "_sum/EssSoc");

		this.wait(6);
		answer(this.grid);
		answer(this.pv);
		this.assertQuality(COMMUNICATION_FAILED, "_sum/ProductionActivePower");
		this.assertQuality(COMMUNICATION_FAILED, "_sum/ProductionActiveEnergy");
		this.assertQuality(COMMUNICATION_FAILED, "_sum/ConsumptionActivePower");
		this.assertQuality(COMMUNICATION_FAILED, "_sum/GridToConsumptionEnergy");
		this.assertQuality(VALID, "_sum/GridActivePower");
	}

	@Test
	void anAssetThatIsNotCheckedNeverCountsAsValid() throws Exception {
		this.components.add(new DummyManagedSymmetricEss("ess0").withActivePower(500));
		this.allAnswer();
		this.sut.update(this.components);
		this.assertQuality(null, "ess0/ActivePower");
		this.assertQuality(null, "_sum/EssActivePower");
		this.assertQuality(null, "_sum/ConsumptionActivePower");
		this.assertQuality(VALID, "_sum/GridActivePower");
		assertEquals(true, this.sut.channel(QualityCheck.ChannelId.DEVICE_NOT_CHECKED).getNextValue().get());

		this.wait(6);
		this.assertQuality(COMMUNICATION_FAILED, "_sum/ConsumptionActivePower");
	}

	/** For example a cluster, which reads no device itself. */
	private static DummyManagedSymmetricEss cluster(String... ids) {
		return new DummyManagedSymmetricEss("ess0") {
			@Override
			public ComponentContext getComponentContext() {
				final var properties = new Hashtable<String, Object>();
				properties.put("ess.ids", ids);
				return new DummyComponentContext(properties);
			}
		};
	}

	@Test
	void aClusterIsAsGoodAsItsWorstBattery() throws Exception {
		final var one = new DummyManagedSymmetricEss("ess1");
		final var two = new DummyManagedSymmetricEss("ess2");
		final var cluster = cluster("ess1", "ess2");
		for (var ess : List.of(one, two)) {
			ess._channel("ActivePower").setMetaInfo("register");
			set(ess, "ActivePower", 500);
		}
		set(cluster, "ActivePower", 1000);
		this.components.addAll(List.of(cluster, one, two));
		this.sut.update(this.components);
		this.assertQuality(VALID, "ess0/ActivePower");
		this.wait(6);
		set(one, "ActivePower", 500);
		set(cluster, "ActivePower", 500);
		this.assertQuality(COMMUNICATION_FAILED, "ess0/ActivePower");

		// A battery that the settings name and that does not run
		set(two, "ActivePower", 500);
		this.assertQuality(VALID, "ess0/ActivePower");
		this.components.remove(two);
		this.sut.update(this.components);
		this.assertQuality(COMMUNICATION_FAILED, "ess0/ActivePower");
	}

	@Test
	void otherChannelsHaveNoQuality() throws Exception {
		this.allAnswer();
		this.assertQuality(null, "meter1/State");
		this.assertQuality(null, "meter1/Missing");
		this.assertQuality(null, "meter9/ActivePower");
		this.assertQuality(null, "_sum/GridBuyPrice");
	}

	@Test
	void aChannelThatCanOnlyBeWrittenHasNoQuality() throws Exception {
		final var ess = new DummyManagedSymmetricEss("ess0");
		ess._channel("ActivePower").setMetaInfo("register");
		this.components.add(ess);
		this.sut.update(this.components);
		set(ess, "ActivePower", 500);
		this.assertQuality(VALID, "ess0/ActivePower");
		assertEquals(AccessMode.WRITE_ONLY, ess._channel("SetActivePowerEquals").channelDoc().getAccessMode());
		this.assertQuality(null, "ess0/SetActivePowerEquals");
	}

	@Test
	void theComponentShowsUnreachableDevices() {
		this.allAnswer();
		this.sut.update(this.components);
		assertEquals(0, this.sut.channel(QualityCheck.ChannelId.NOT_VALID_CHANNELS).getNextValue().get());
		this.wait(6);
		answer(this.grid);
		this.sut.update(this.components);
		assertEquals(2, this.sut.channel(QualityCheck.ChannelId.UNREACHABLE_DEVICES).getNextValue().get());
		assertEquals(6, this.sut.channel(QualityCheck.ChannelId.NOT_VALID_CHANNELS).getNextValue().get());
		assertEquals("Unreachable:meter1,meter2", this.sut.debugLog());
	}

	@Test
	void aReplacedComponentIsWatchedAgain() throws Exception {
		this.allAnswer();
		final var replaced = new DummyElectricityMeter("meter1").withMeterType(MeterType.PRODUCTION);
		replaced._channel("ActivePower").setMetaInfo("register");
		this.components.set(1, replaced);
		this.sut.update(this.components);
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActivePower");
		// The old Component is not heard any more
		answer(this.pv);
		this.assertQuality(COMMUNICATION_FAILED, "meter1/ActivePower");
		set(replaced, "ActivePower", 1);
		this.assertQuality(VALID, "meter1/ActivePower");
	}

	@Test
	void aChannelThatADriverAddsLaterIsWatched() throws Exception {
		this.allAnswer();
		this.pv._channel("Voltage").setMetaInfo("register");
		this.sut.update(this.components);
		set(this.pv, "Voltage", 230000);
		this.assertQuality(VALID, "meter1/Voltage");
	}

	@Test
	void thresholdsCanBeSet() throws Exception {
		this.sut.use(new Thresholds(new String[] { "meter=20/90" }, new String[] { "meter1/ActivePower=10" }));
		this.allAnswer();
		this.wait(11);
		set(this.pv, "Frequency", 50000);
		this.assertQuality(STALE, "meter1/ActivePower");
		this.assertQuality(VALID, "meter2/ActivePower");
		this.wait(10);
		this.assertQuality(COMMUNICATION_FAILED, "meter2/ActivePower");
	}

	@Test
	void aWrongThresholdIsReportedAndLeftOut() {
		final var thresholds = new Thresholds(
				new String[] { "meter=5", "boiler=5/60", "storage=0/60", "battery=7/70", "", "x" },
				new String[] { "meter1=5", "meter1/ActivePower=x", "meter1/ActivePower=5=6" });
		assertEquals(List.of("meter=5", "boiler=5/60", "storage=0/60", "x", "meter1=5", "meter1/ActivePower=x",
				"meter1/ActivePower=5=6"), thresholds.faults());
		assertEquals(TimeUnit.SECONDS.toNanos(7), thresholds.ofDevice(AssetClass.BATTERY));
		assertEquals(TimeUnit.SECONDS.toNanos(5), thresholds.ofDevice(AssetClass.METER));
	}

	/** Shows a site total that a new OpenEMS release adds or renames. */
	@Test
	void everySiteTotalHasItsSources() {
		final var notCalculatedFromAssets = List.of("GridBuyPrice", "GridSellPrice", "HasIgnoredComponentStates");
		for (var channel : Sum.ChannelId.values()) {
			assertTrue(SiteTotals.sourcesOf(channel.id()) != null || notCalculatedFromAssets.contains(channel.id()),
					channel.id());
		}
	}
}
