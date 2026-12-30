package io.eneros.edge.modes;

import static io.eneros.edge.control.api.Request.PowerRange.NO_LOWER;
import static io.openems.edge.common.type.Phase.SingleOrAllPhase.ALL;
import static io.openems.edge.ess.power.api.Pwr.ACTIVE;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.ToIntFunction;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.configstore.api.BackupRules;
import io.eneros.edge.control.api.Decision;
import io.eneros.edge.control.api.EnerosController;
import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;
import io.eneros.edge.control.api.SetpointRequests;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.control.api.UtilityGrid.Condition;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.Level;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.controller.api.Controller;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.SymmetricEss;
import io.openems.edge.meter.api.ElectricityMeter;

/**
 * Coordinates the battery, the solar power and a backup generator while the utility
 * grid is absent, and keeps a reserve in the battery before that. See the Detailed
 * Design Document, section 7.4.
 */
@Designate(ocd = BackupConfig.class, factory = true)
@Component(//
		name = "EnerOS.Controller.Backup", //
		immediate = true, //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		service = { Controller.class, OpenemsComponent.class, Requester.class })
public class Backup extends EnerosController {

	/** Below this power, the generator does not carry the load yet. */
	static final int NO_LOAD = 100;
	private static final int MILLIVOLT = 1000;
	private static final String POWER_LIMIT = "/ActivePowerLimit";

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		BACKUP_STATE(Doc.of(BackupState.values()) //
				.text("Whether there is an outage, and what the generator does")),
		GENERATOR_FAILED(Doc.of(Level.WARNING) //
				.text("The generator did not start or stopped by itself. It is not started again in this outage")),
		SETTINGS_NOT_VALID(Doc.of(Level.WARNING) //
				.text("The settings are not valid, so the Controller does not run"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(Backup.class);
	private final LongSupplier clock;
	private final ToIntFunction<ManagedSymmetricEss> lowestPower;
	private final Outage outage = new Outage();
	private final Generator generator = new Generator();
	private final Reserve reserve = new Reserve();
	private final Arrivals ofGenerator = new Arrivals();
	private final Arrivals ofBattery = new Arrivals();
	private volatile BackupConfig config;
	private volatile String fault;
	/** The power that would bring the generator to 0 W, or null while it carries no load. */
	private Integer required;
	/** The generator power that was used for it. */
	private int usedGeneratorPower;
	/** The solar power that the load and the generator allow with it, or null. */
	private Integer solarForLoad;
	private Long waitsSince;

	@Reference
	ComponentManager componentManager;
	@Reference
	SetpointRequests setpointRequests;
	@Reference
	ChannelQuality quality;
	@Reference
	UtilityGrid utilityGrid;

	public Backup() {
		this(System::nanoTime, b -> b.getPower().getMinPower(b, ALL, ACTIVE));
	}

	Backup(LongSupplier clock, ToIntFunction<ManagedSymmetricEss> lowestPower) {
		super(ChannelId.values());
		this.clock = clock;
		this.lowestPower = lowestPower;
	}

	@Activate
	void activate(ComponentContext context, BackupConfig config) {
		super.activate(context, config.id(), config.alias(), config.enabled(), config.mode());
		this.use(config);
		this.show();
	}

	/** Other settings can change while the generator runs. Only the mode starts again. */
	@Modified
	synchronized void modified(ComponentContext context, BackupConfig config) {
		super.modified(context, config.id(), config.alias(), config.enabled(), config.mode());
		this.use(config);
		if (config.mode() != Mode.AUTOMATIC) {
			this.outage.reset();
			this.generator.reset();
			this.waitsSince = null;
			this.forget();
		}
		this.show();
	}

	@Override
	@Deactivate
	protected synchronized void deactivate() {
		this.ofGenerator.close();
		this.ofBattery.close();
		super.deactivate();
	}

	private void use(BackupConfig config) {
		this.config = config;
		final var faults = new BackupRules(config.generatorMeter_id(), config.startChannel(),
				config.startCondition() == StartCondition.STATE_OF_CHARGE, config.startSoc(), config.stopSoc(),
				config.minGeneratorPower(), config.maxGeneratorPower()).faults();
		this.fault = faults.isEmpty() ? null : "The setting " + faults.get(0).setting() + " " + faults.get(0).text();
		if (this.fault != null && config.mode() == Mode.AUTOMATIC) {
			this.log.warn("[{}] {}", config.id(), this.fault);
		}
	}

	@Override
	protected SetpointRequests setpointRequests() {
		return this.setpointRequests;
	}

	@Override
	protected Decision manual() {
		final var config = this.config;
		final var requests = new ArrayList<Request>();
		requests.add(new Request.PowerRange(config.ess_id(), config.manualMinPower(), config.manualMaxPower()));
		if (!config.startChannel().isBlank()) {
			requests.add(new Request.ChannelValue(config.startChannel(), config.manualStart()));
		}
		return new Decision(requests, "Fixed values of the settings");
	}

	@Override
	protected synchronized Decision automatic() throws OpenemsNamedException {
		final var config = this.config;
		if (this.fault != null) {
			return Decision.none(this.fault);
		}
		final var now = TimeUnit.NANOSECONDS.toSeconds(this.clock.getAsLong());
		final ManagedSymmetricEss battery = this.componentManager.getComponent(config.ess_id());
		final var generatorMeter = config.generatorMeter_id().isBlank() ? null
				: this.componentManager.<ElectricityMeter>getComponent(config.generatorMeter_id());
		final var isRunning = this.isRunning(generatorMeter);
		final var generatorPower = Boolean.TRUE.equals(isRunning) ? generatorMeter.getActivePower().orElse(0) : 0;
		final var soc = this.isValid(battery.id(), SymmetricEss.ChannelId.SOC) ? battery.getSoc().get() : null;

		final var isOffGrid = this.isOffGrid(battery);
		final var condition = this.utilityGrid.state().condition();
		final var isOutage = this.outage.update(signOf(isOffGrid, condition, generatorPower), now, config.outageDelay(),
				config.returnDelay());
		if (isOutage == null) {
			return Decision.none("It is not known yet whether there is an outage");
		}
		final var isRelayOn = this.isRelayOn();
		if (this.generator.state() == BackupState.UNDEFINED && isRelayOn == null && !config.startChannel().isBlank()) {
			// The generator can be running. A relay board that does not answer must not block the rest
			this.waitsSince = this.waitsSince == null ? now : this.waitsSince;
			if (now - this.waitsSince < config.startTimeout()) {
				return Decision.none("Waiting for the state of the start relay");
			}
		}
		this.waitsSince = null;

		final var before = this.generator.state();
		this.generator.update(new Generator.Seen(isOutage, condition == Condition.USABLE, soc, isRunning, isRelayOn), now,
				config);
		this.show();
		if (this.generator.state() != before) {
			this.log(this.generator.state());
		}
		if (!isOutage) {
			this.forget();
			return this.keepReserve(battery, soc);
		}
		return this.supply(battery, generatorMeter, isRunning, generatorPower, isOffGrid);
	}

	private static Outage.Sign signOf(boolean isOffGrid, Condition condition, int generatorPower) {
		if (isOffGrid || condition == Condition.ABSENT) {
			return Outage.Sign.LOST;
		}
		if (condition == Condition.UNKNOWN) {
			return Outage.Sign.UNKNOWN;
		}
		// The transfer switch can wait before it goes back to the utility grid
		return Math.abs(generatorPower) > NO_LOAD ? Outage.Sign.UNKNOWN : Outage.Sign.BACK;
	}

	private boolean isOffGrid(ManagedSymmetricEss battery) {
		final var mode = battery.getGridMode();
		return (mode == GridMode.OFF_GRID || mode == GridMode.OFF_GRID_GENSET)
				&& this.isValid(battery.id(), SymmetricEss.ChannelId.ACTIVE_POWER);
	}

	/** Returns null if it is not known. */
	private Boolean isRunning(ElectricityMeter meter) {
		if (meter == null || !this.isValid(meter.id(), ElectricityMeter.ChannelId.ACTIVE_POWER)) {
			return null;
		}
		final var voltage = meter.getVoltage().get();
		return voltage == null ? null : voltage >= (long) this.config.minGeneratorVoltage() * MILLIVOLT;
	}

	private Boolean isRelayOn() throws OpenemsNamedException {
		if (this.config.startChannel().isBlank()) {
			return null;
		}
		final Channel<Boolean> relay = this.componentManager
				.getChannel(ChannelAddress.fromString(this.config.startChannel()));
		return relay.value().get();
	}

	// ---- no outage ----

	private Decision keepReserve(ManagedSymmetricEss battery, Integer soc) {
		final var config = this.config;
		if (config.reserveSoc() > 0 && soc != null
				&& this.reserve.isReached(soc, config.reserveSoc(), config.reserveDistance())) {
			return this.decide(new Request.PowerRange(battery.id(), NO_LOWER, 0), null, "Keeps the reserve for an outage");
		}
		return this.decide(null, null, "There is no outage");
	}

	// ---- outage ----

	private Decision supply(ManagedSymmetricEss battery, ElectricityMeter generatorMeter, Boolean isRunning,
			int generatorPower, boolean isOffGrid) throws OpenemsNamedException {
		final var config = this.config;
		// A power that is requested now would act when the generator takes over
		final var hold = new Request.PowerRange(battery.id(), 0, 0);
		final var isBatteryValid = this.isValid(battery.id(), SymmetricEss.ChannelId.ACTIVE_POWER);
		if (isRunning == null && this.generator.state() == BackupState.GENERATOR_ON) {
			this.forget();
			return this.decide(hold, 0, "The power of the generator is not known");
		}
		if (!Boolean.TRUE.equals(isRunning)) {
			this.forget();
			final var solar = isOffGrid && isBatteryValid
					? this.solarForLoad(battery.getActivePower().getOrError(), 0)
					: null;
			return this.decide(hold, this.withCharging(solar, battery), switch (this.generator.state()) {
			case STARTING -> "Outage. The generator starts";
			case WAITING -> "Outage. The generator did not start. Waits for the next attempt";
			case FAILED -> "Outage. " + this.generator.failure();
			default -> "Outage. The generator is off";
			});
		}
		if (!isBatteryValid) {
			this.forget();
			return this.decide(hold, 0, "The power of the battery is not known");
		}
		if (this.required == null && Math.abs(generatorPower) <= NO_LOAD) {
			return this.decide(hold, null, "Outage. The generator does not carry the load yet");
		}

		this.ofGenerator.watch(generatorMeter.getActivePowerChannel());
		this.ofBattery.watch(battery.getActivePowerChannel());
		if (this.required != null && generatorPower == this.usedGeneratorPower) {
			this.ofGenerator.reset(); // as in the grid limit: a repeated value makes the power swing
		}
		if (this.required == null || this.ofGenerator.hasArrived() && this.ofBattery.hasArrived()) {
			this.ofGenerator.reset();
			this.ofBattery.reset();
			this.usedGeneratorPower = generatorPower;
			this.required = generatorPower + battery.getActivePower().getOrError();
			this.solarForLoad = this.solarForLoad(this.required, config.minGeneratorPower());
		}
		final var lower = this.required - config.maxGeneratorPower();
		final var mostForMinimum = this.required - config.minGeneratorPower();
		final var upper = this.isChargingWanted(battery)
				? Math.max(lower, Math.min(mostForMinimum, -config.chargePower()))
				: mostForMinimum;
		return this.decide(new Request.PowerRange(battery.id(), lower, upper), this.withCharging(this.solarForLoad, battery),
				"Outage. The generator supplies the load");
	}

	private boolean isChargingWanted(ManagedSymmetricEss battery) {
		final var config = this.config;
		if (config.chargePower() <= 0) {
			return false;
		}
		final var stopSoc = config.stopSoc();
		return stopSoc < 0 || battery.getSoc().orElse(0) < stopSoc;
	}

	/** Gets the load without the lowest generator power, or null without a solar inverter. */
	private Integer solarForLoad(int batteryAndGenerator, int minGeneratorPower) throws OpenemsNamedException {
		if (this.config.pvInverter_id().isBlank()) {
			return null;
		}
		final ElectricityMeter inverter = this.componentManager.getComponent(this.config.pvInverter_id());
		final var solar = this.isValid(inverter.id(), ElectricityMeter.ChannelId.ACTIVE_POWER)
				? inverter.getActivePower().orElse(0)
				: 0; // at night, many inverters do not answer
		return batteryAndGenerator + solar - minGeneratorPower;
	}

	/** What the battery can charge changes on its own, so it counts in every cycle. */
	private Integer withCharging(Integer solarForLoad, ManagedSymmetricEss battery) {
		return solarForLoad == null ? null
				: Integer.valueOf(Math.max(0, solarForLoad + Math.max(0, -this.lowestPower.applyAsInt(battery))));
	}

	private Decision decide(Request battery, Integer solar, String reason) {
		final var config = this.config;
		final List<Request> requests = new ArrayList<>();
		if (battery != null) {
			requests.add(battery);
		}
		if (!config.startChannel().isBlank()) {
			requests.add(new Request.ChannelValue(config.startChannel(), this.generator.isWanted()));
		}
		if (solar != null && !config.pvInverter_id().isBlank()) {
			requests.add(new Request.ChannelValue(config.pvInverter_id() + POWER_LIMIT, solar));
		}
		return new Decision(requests, reason);
	}

	private boolean isValid(String componentId, io.openems.edge.common.channel.ChannelId channel) {
		return this.quality.of(new ChannelAddress(componentId, channel.id())).orElse(null) == Quality.VALID;
	}

	/** Old values must not count when the generator takes over again. */
	private void forget() {
		this.required = null;
		this.solarForLoad = null;
		this.ofGenerator.reset();
		this.ofBattery.reset();
	}

	private void show() {
		final var state = this.generator.state();
		this.channel(ChannelId.BACKUP_STATE).setNextValue(state);
		this.channel(ChannelId.GENERATOR_FAILED).setNextValue(state == BackupState.FAILED);
		this.channel(ChannelId.SETTINGS_NOT_VALID)
				.setNextValue(this.fault != null && this.config.mode() == Mode.AUTOMATIC);
	}

	private void log(BackupState state) {
		if (state == BackupState.FAILED) {
			this.log.warn("[{}] {}. It is not started again in this outage", this.id(), this.generator.failure());
		} else {
			this.log.info("[{}] {}", this.id(), state.getName());
		}
	}
}
