package io.eneros.edge.modes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Request.ChannelValue;
import io.eneros.edge.control.api.Request.PowerRange;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.meter.test.DummyElectricityMeter;

class BackupTest {

	private static final PowerRange HOLD = new PowerRange("ess0", 0, 0);

	private static final class Relays extends AbstractOpenemsComponent implements OpenemsComponent {
		private enum ChannelId implements io.openems.edge.common.channel.ChannelId {
			RELAY_1(Doc.of(OpenemsType.BOOLEAN));

			private final Doc doc;

			private ChannelId(Doc doc) {
				this.doc = doc;
			}

			@Override
			public Doc doc() {
				return this.doc;
			}
		}

		private Relays() {
			super(OpenemsComponent.ChannelId.values(), ChannelId.values());
			super.activate(null, "io0", "", true);
		}
	}

	/** The settings that a test changes. All others have their default. */
	private final Map<String, Object> settings = new HashMap<>(Map.of("ess_id", "ess0", "mode", Mode.AUTOMATIC,
			"generatorMeter_id", "meter1", "minGeneratorPower", 1500, "maxGeneratorPower", 6000, "startChannel",
			"io0/Relay1", "startSoc", 30, "stopSoc", 60, "pvInverter_id", "pv0"));
	private long seconds = 1000;
	private int lowestPower = -5000;
	private final Backup sut = new Backup(() -> TimeUnit.SECONDS.toNanos(this.seconds), _ -> this.lowestPower);
	private final DummyManagedSymmetricEss battery = new DummyManagedSymmetricEss("ess0");
	private final DummyElectricityMeter generator = new DummyElectricityMeter("meter1");
	private final DummyElectricityMeter solar = new DummyElectricityMeter("pv0");
	private final Relays relays = new Relays();
	private final UtilityGrid.State usable = UtilityGrid.State.usable(new DummyElectricityMeter("meter0"));
	private final UtilityGrid.State absent = UtilityGrid.State.absent("The utility grid has no voltage");
	private UtilityGrid.State grid = this.usable;
	private final Set<String> notValid = new HashSet<>();
	private List<Request> requests;

	private BackupConfig config() {
		return (BackupConfig) Proxy.newProxyInstance(BackupConfig.class.getClassLoader(),
				new Class<?>[] { BackupConfig.class },
				(_, method, _) -> this.settings.getOrDefault(method.getName(), method.getDefaultValue()));
	}

	@BeforeEach
	void before() throws Exception {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.battery).addComponent(this.generator)
				.addComponent(this.solar).addComponent(this.relays);
		this.sut.setpointRequests = (_, requests) -> this.requests = requests;
		this.sut.utilityGrid = () -> this.grid;
		this.sut.quality = new ChannelQuality() {
			@Override
			public Optional<Quality> of(ChannelAddress channel) {
				return BackupTest.this.notValid.contains(channel.toString()) ? Optional.of(Quality.STALE)
						: Optional.of(Quality.VALID);
			}

			@Override
			public Optional<Boolean> isReachable(String componentId) {
				return Optional.empty();
			}
		};
		this.battery.withGridMode(GridMode.ON_GRID).withSoc(50).withActivePower(0);
		this.solar.withActivePower(0);
		this.generator.withVoltage(0).withActivePower(0);
		this.relay(false);
		this.sut.activate(null, this.config());
	}

	private static <T> void arrive(Channel<T> channel, T value) {
		channel.setNextValue(value);
		channel.nextProcessImage();
	}

	private void relay(Boolean isOn) {
		arrive(this.relays.<Channel<Boolean>>channel(Relays.ChannelId.RELAY_1), isOn);
	}

	private void set(String name, Object value) {
		this.settings.put(name, value);
		this.sut.modified(null, this.config());
	}

	/** Lets some seconds pass, with one control cycle each. */
	private void pass(int seconds) throws Exception {
		for (var i = 0; i < seconds; i++) {
			this.seconds++;
			this.sut.run();
		}
	}

	private void power(int generator, int battery) {
		arrive(this.generator.getActivePowerChannel(), generator);
		arrive(this.battery.getActivePowerChannel(), battery);
	}

	private void startOutage() throws Exception {
		this.pass(6);
		this.grid = this.absent;
		this.battery.withGridMode(GridMode.OFF_GRID);
		this.pass(6);
	}

	private void startGenerator() throws Exception {
		this.startOutage();
		this.battery.withSoc(30);
		this.pass(1);
		this.assertState(BackupState.STARTING);
		this.generator.withVoltage(230_000);
		this.pass(1);
		this.assertState(BackupState.GENERATOR_ON);
	}

	private void assertState(BackupState expected) {
		assertEquals(expected.getValue(), this.sut.channel(Backup.ChannelId.BACKUP_STATE).getNextValue().get());
		assertEquals(expected == BackupState.FAILED,
				this.sut.channel(Backup.ChannelId.GENERATOR_FAILED).getNextValue().get());
	}

	private void assertRequests(Request... expected) {
		assertEquals(List.of(expected), this.requests);
	}

	private void assertReason(String expected) {
		assertEquals(expected, this.sut._channel("Reason").getNextValue().get());
	}

	private static ChannelValue start(boolean isOn) {
		return new ChannelValue("io0/Relay1", isOn);
	}

	private static ChannelValue solar(int limit) {
		return new ChannelValue("pv0/ActivePowerLimit", limit);
	}

	private static PowerRange range(int lower, int upper) {
		return new PowerRange("ess0", lower, upper);
	}

	// ---- no outage ----

	@Test
	void requestsOnlyTheRelayWithoutAnOutage() throws Exception {
		this.pass(1);
		this.assertRequests();
		this.pass(6);
		this.assertState(BackupState.NO_OUTAGE);
		this.assertRequests(start(false));
		this.battery.withSoc(20); // no start on the grid
		this.pass(10);
		this.assertRequests(start(false));
	}

	@Test
	void keepsTheReserve() throws Exception {
		this.set("reserveSoc", 40);
		this.pass(7);
		this.assertRequests(start(false));
		this.battery.withSoc(40);
		this.pass(1);
		this.assertRequests(range(PowerRange.NO_LOWER, 0), start(false));
		this.battery.withSoc(42);
		this.pass(1);
		this.assertRequests(range(PowerRange.NO_LOWER, 0), start(false));
		this.battery.withSoc(43);
		this.pass(1);
		this.assertRequests(start(false));
		this.battery.withSoc(39);
		this.notValid.add("ess0/Soc");
		this.pass(1);
		this.assertRequests(start(false));
	}

	// ---- the generator ----

	@Test
	void startsAndStopsByTheStateOfCharge() throws Exception {
		this.startOutage();
		this.assertState(BackupState.GENERATOR_OFF);
		this.battery.withSoc(31);
		this.pass(20);
		this.assertState(BackupState.GENERATOR_OFF);
		this.battery.withSoc(30);
		this.pass(1);
		this.assertState(BackupState.STARTING);
		this.generator.withVoltage(230_000);
		this.battery.withSoc(59);
		this.pass(5);
		this.assertState(BackupState.GENERATOR_ON);
		this.battery.withSoc(60);
		this.pass(1);
		this.assertState(BackupState.GENERATOR_OFF);
		assertEquals(start(false), this.requests.get(1));
	}

	@Test
	void canStartAtEveryOutage() throws Exception {
		this.set("startCondition", StartCondition.OUTAGE);
		this.battery.withSoc(100);
		this.startOutage();
		this.pass(1);
		this.assertState(BackupState.STARTING);
		this.generator.withVoltage(230_000);
		this.pass(100);
		this.assertState(BackupState.GENERATOR_ON);
	}

	@Test
	void startsWithoutAValidStateOfCharge() throws Exception {
		this.startOutage();
		this.notValid.add("ess0/Soc");
		this.pass(4);
		this.assertState(BackupState.GENERATOR_OFF);
		this.pass(1);
		this.assertState(BackupState.STARTING);
	}

	@Test
	void doesNotStartWhenOnlyTheTransferSwitchWaits() throws Exception {
		this.startOutage();
		this.grid = this.usable; // the battery still reports off-grid
		this.battery.withSoc(20);
		this.pass(100);
		this.assertState(BackupState.GENERATOR_OFF);
	}

	@Test
	void givesUpAfterTheLastAttempt() throws Exception {
		this.startOutage();
		this.battery.withSoc(20);
		this.pass(1);
		for (var attempt = 1; attempt <= 2; attempt++) {
			this.assertState(BackupState.STARTING);
			this.pass(60);
			this.assertState(BackupState.WAITING);
			assertEquals(start(false), this.requests.get(1));
			this.pass(31);
		}
		this.assertState(BackupState.STARTING);
		this.pass(60);
		this.assertState(BackupState.FAILED);
		this.assertReason("Outage. The generator did not start");
		this.pass(500);
		this.set("startSoc", 31); // another setting does not start it again
		this.pass(10);
		this.assertState(BackupState.FAILED);
		this.set("mode", Mode.OFF);
		this.set("mode", Mode.AUTOMATIC);
		this.pass(8);
		this.assertState(BackupState.STARTING);
	}

	@Test
	void doesNotStartAGeneratorAgainThatStoppedByItself() throws Exception {
		this.startGenerator();
		this.generator.withVoltage(0);
		this.pass(2);
		this.assertState(BackupState.GENERATOR_ON);
		this.pass(1);
		this.assertState(BackupState.FAILED);
		this.assertReason("Outage. The generator stopped by itself");
		assertEquals(start(false), this.requests.get(1));
		this.pass(500);
		this.assertState(BackupState.FAILED);
		this.battery.withGridMode(GridMode.ON_GRID);
		this.grid = this.usable;
		this.pass(61);
		this.assertState(BackupState.NO_OUTAGE);
		this.grid = this.absent;
		this.pass(7);
		this.assertState(BackupState.STARTING);
	}

	@Test
	void continuesAfterARestartOfEdge() throws Exception {
		this.relay(null);
		this.grid = this.absent;
		this.generator.withVoltage(230_000).withActivePower(2000);
		this.pass(10);
		this.assertRequests();
		this.assertReason("Waiting for the state of the start relay");
		this.relay(true);
		this.pass(1);
		this.assertState(BackupState.GENERATOR_ON);
		assertEquals(start(true), this.requests.get(1));
	}

	@Test
	void aRelayThatDoesNotAnswerDoesNotBlockTheRest() throws Exception {
		this.relay(null);
		this.pass(100);
		this.assertState(BackupState.NO_OUTAGE);
	}

	@Test
	void theOutageEndsOnlyWhenTheGeneratorCarriesNoLoad() throws Exception {
		this.startGenerator();
		this.power(2000, 0);
		this.battery.withGridMode(GridMode.ON_GRID);
		this.grid = this.usable; // the generator meter is not set in the settings of the site
		this.pass(500);
		this.assertState(BackupState.GENERATOR_ON);
		this.power(0, 0);
		this.pass(60);
		this.assertState(BackupState.GENERATOR_ON);
		this.pass(1);
		this.assertState(BackupState.NO_OUTAGE);
		this.assertRequests(start(false));
	}

	@Test
	void followsAGeneratorThatTheTransferSwitchStarts() throws Exception {
		this.set("startChannel", "");
		this.startOutage();
		this.assertState(BackupState.GENERATOR_OFF);
		this.assertRequests(HOLD, solar(5000));
		this.generator.withVoltage(230_000);
		this.power(2000, 0);
		this.pass(1);
		this.assertState(BackupState.GENERATOR_ON);
		this.assertRequests(range(-4000, 500), solar(5500));
		this.generator.withVoltage(0);
		this.pass(1);
		this.assertState(BackupState.GENERATOR_OFF);
	}

	// ---- battery and solar ----

	@Test
	void holdsTheBatteryUntilTheGeneratorCarriesTheLoad() throws Exception {
		this.startOutage();
		this.battery.withActivePower(2000);
		this.pass(1);
		this.assertRequests(HOLD, start(false), solar(7000));
		this.battery.withSoc(30);
		this.pass(1);
		this.assertRequests(HOLD, start(true), solar(7000));
		this.generator.withVoltage(230_000);
		this.pass(1);
		this.assertRequests(HOLD, start(true));
		this.assertReason("Outage. The generator does not carry the load yet");
	}

	@Test
	void keepsTheGeneratorWithinItsLimits() throws Exception {
		this.startGenerator();
		this.power(9000, 0);
		this.pass(1);
		this.assertRequests(range(3000, 7500), start(true), solar(12500));
		this.power(9000, 3000); // the meter repeats its old value
		this.pass(1);
		this.assertRequests(range(3000, 7500), start(true), solar(12500));
		this.power(-2000, 3000);
		this.pass(1);
		this.assertRequests(range(-5000, -500), start(true), solar(4500));
	}

	@Test
	void chargesOnTheGenerator() throws Exception {
		this.set("chargePower", 3000);
		this.startGenerator();
		this.power(2000, 0);
		this.pass(1);
		assertEquals(range(-4000, -3000), this.requests.get(0));
		this.power(7000, -2500);
		this.pass(1);
		assertEquals(range(-1500, -1500), this.requests.get(0)); // the highest power counts first
	}

	@Test
	void limitsSolarToWhatTheBatteryCanTake() throws Exception {
		this.startOutage();
		this.battery.withActivePower(-4000);
		this.solar.withActivePower(5000);
		this.lowestPower = 0; // full
		this.pass(1);
		this.assertRequests(HOLD, start(false), solar(1000));
		this.battery.withSoc(20);
		this.pass(1);
		this.generator.withVoltage(230_000);
		this.power(-4000, 0);
		this.pass(1);
		this.assertRequests(range(-10000, -5500), start(true), solar(0));
		this.notValid.add("pv0/ActivePower");
		this.power(1000, 0);
		this.pass(1);
		assertEquals(solar(0), this.requests.get(2));
	}

	@Test
	void whatTheBatteryCanChargeCountsInEveryCycle() throws Exception {
		this.startGenerator();
		this.power(3000, 0);
		this.pass(1);
		assertEquals(solar(6500), this.requests.get(2));
		this.lowestPower = 0; // full now, while the generator power stays the same
		this.pass(1);
		assertEquals(solar(1500), this.requests.get(2));
		this.lowestPower = -2000;
		this.pass(1);
		assertEquals(solar(3500), this.requests.get(2));
	}

	@Test
	void doesNotLimitSolarWithoutAnIsland() throws Exception {
		this.pass(6);
		this.grid = this.absent;
		this.pass(6);
		this.assertRequests(HOLD, start(false));
		this.set("pvInverter_id", "");
		this.battery.withGridMode(GridMode.OFF_GRID);
		this.pass(1);
		this.assertRequests(HOLD, start(false));
	}

	@Test
	void holdsBatteryAndSolarWithoutValues() throws Exception {
		this.startGenerator();
		this.power(3000, 0);
		this.pass(1);
		this.notValid.add("meter1/ActivePower");
		this.pass(100);
		this.assertState(BackupState.GENERATOR_ON);
		this.assertRequests(HOLD, start(true), solar(0));
		this.notValid.clear();
		this.notValid.add("ess0/ActivePower");
		this.pass(1);
		this.assertRequests(HOLD, start(true), solar(0));
	}

	// ---- settings ----

	@Test
	void doesNotRunWithWrongSettings() throws Exception {
		this.set("stopSoc", 30);
		this.pass(10);
		this.assertRequests();
		this.assertReason("The setting stopSoc is not above startSoc, or above 100");
		assertEquals(true, this.sut.channel(Backup.ChannelId.SETTINGS_NOT_VALID).getNextValue().get());
		this.set("stopSoc", 60);
		assertEquals(false, this.sut.channel(Backup.ChannelId.SETTINGS_NOT_VALID).getNextValue().get());
	}

	@Test
	void worksWithoutAGenerator() throws Exception {
		this.settings.keySet().removeAll(
				Set.of("generatorMeter_id", "minGeneratorPower", "maxGeneratorPower", "startChannel", "startSoc", "stopSoc"));
		this.sut.modified(null, this.config());
		this.startOutage();
		this.battery.withSoc(5);
		this.pass(100);
		this.assertState(BackupState.GENERATOR_OFF);
		this.assertRequests(HOLD, solar(5000));
	}

	@Test
	void hasAManualMode() throws Exception {
		this.set("mode", Mode.MANUAL);
		this.pass(1);
		this.assertRequests(range(0, 0), start(false));
		this.settings.putAll(Map.of("manualMinPower", -500, "manualMaxPower", 700));
		this.set("manualStart", true);
		this.pass(1);
		this.assertRequests(range(-500, 700), start(true));
		this.set("mode", Mode.OFF);
		this.pass(1);
		this.assertRequests();
	}
}
