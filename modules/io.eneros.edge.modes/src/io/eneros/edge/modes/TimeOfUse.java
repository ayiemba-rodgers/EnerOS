package io.eneros.edge.modes;

import static io.eneros.edge.control.api.Request.PowerRange.NO_LOWER;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.clock.api.EdgeClock;
import io.eneros.edge.configstore.api.Schedule;
import io.eneros.edge.configstore.api.Schedule.Action;
import io.eneros.edge.configstore.api.Schedule.NotValidException;
import io.eneros.edge.configstore.api.Schedule.Period;
import io.eneros.edge.control.api.Decision;
import io.eneros.edge.control.api.EnerosController;
import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;
import io.eneros.edge.control.api.SetpointRequests;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.Level;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.meta.Meta;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.controller.api.Controller;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.SymmetricEss;

/**
 * Charges a battery or keeps its energy during the periods of a schedule. Outside
 * them, it leaves the battery to the Controllers below. See the Detailed Design
 * Document, section 7.5.
 */
@Designate(ocd = TimeOfUseConfig.class, factory = true)
@Component(//
		name = "EnerOS.Controller.TimeOfUse", //
		immediate = true, //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		service = { Controller.class, OpenemsComponent.class, Requester.class })
public class TimeOfUse extends EnerosController {

	private static final int DEFAULT_MAX_CLOCK_ERROR = 60;
	private static final int HIGHEST_MAX_CLOCK_ERROR = 3600;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		ACTIVE_PERIOD(Doc.of(OpenemsType.STRING) //
				.text("The period of the schedule that is active now")),
		SCHEDULE_NOT_VALID(Doc.of(Level.WARNING) //
				.text("The schedule is not valid, so it does not run"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(TimeOfUse.class);
	private final Clock systemClock;
	private volatile TimeOfUseConfig config;
	/** The schedule, or null if it is not valid. */
	private volatile Schedule schedule;
	private volatile String fault;
	private Period last;
	private boolean isTargetReached;

	@Reference
	ComponentManager componentManager;
	@Reference
	SetpointRequests setpointRequests;
	@Reference
	ChannelQuality quality;
	@Reference
	UtilityGrid utilityGrid;
	@Reference
	Meta meta;
	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	volatile EdgeClock edgeClock;

	public TimeOfUse() {
		this(Clock.systemUTC());
	}

	TimeOfUse(Clock systemClock) {
		super(ChannelId.values());
		this.systemClock = systemClock;
	}

	@Activate
	void activate(ComponentContext context, TimeOfUseConfig config) {
		super.activate(context, config.id(), config.alias(), config.enabled(), config.mode());
		this.use(config);
	}

	@Modified
	synchronized void modified(ComponentContext context, TimeOfUseConfig config) {
		super.modified(context, config.id(), config.alias(), config.enabled(), config.mode());
		this.use(config);
	}

	@Override
	@Deactivate
	protected void deactivate() {
		super.deactivate();
	}

	private void use(TimeOfUseConfig config) {
		this.config = config;
		try {
			this.schedule = Schedule.read(List.of(config.periods()));
			this.fault = null;
		} catch (NotValidException e) {
			this.schedule = null;
			this.fault = "The schedule " + e.getMessage();
			if (config.mode() == Mode.AUTOMATIC) {
				this.log.warn("[{}] {}", config.id(), this.fault);
			}
		}
		this.channel(ChannelId.SCHEDULE_NOT_VALID).setNextValue(
				this.schedule == null && config.mode() == Mode.AUTOMATIC);
		this.enter(null);
	}

	@Override
	protected SetpointRequests setpointRequests() {
		return this.setpointRequests;
	}

	@Override
	protected Decision manual() {
		return Decision.of(new Request.Power(this.config.ess_id(), this.config.manualPower(), false),
				"Fixed power of the settings");
	}

	@Override
	protected synchronized Decision automatic() throws OpenemsNamedException {
		final var schedule = this.schedule;
		if (schedule == null) {
			return this.noPeriod(this.fault);
		}
		final var timezone = this.meta.getTimezone();
		if (timezone == null) {
			return this.noPeriod("The timezone of the site is not set");
		}
		if (!this.isClockGoodEnough()) {
			return this.noPeriod("The clock is not synchronized");
		}
		final var period = schedule.at(LocalDateTime.ofInstant(this.systemClock.instant(), timezone)).orElse(null);
		if (period == null) {
			return this.noPeriod("No period is active");
		}
		this.enter(period);

		final ManagedSymmetricEss battery = this.componentManager.getComponent(this.config.ess_id());
		final var mode = battery.getGridMode();
		if (mode == GridMode.OFF_GRID || mode == GridMode.OFF_GRID_GENSET) {
			return Decision.none("The site is off-grid");
		}
		// On a generator, a period would charge the battery with its power
		final var grid = this.utilityGrid.state();
		if (!grid.isUsable()) {
			return Decision.none(grid.reason());
		}
		if (period.action() == Action.HOLD) {
			return this.hold("Keeps the energy in the battery");
		}
		if (this.quality.of(new ChannelAddress(battery.id(), SymmetricEss.ChannelId.SOC.id()))
				.orElse(null) != Quality.VALID) {
			return Decision.none("The battery sends no valid state of charge");
		}
		final int soc = battery.getSoc().getOrError();
		if (soc >= period.soc()) {
			this.isTargetReached = true;
		} else if (soc <= period.soc() - this.config.targetDistance()) {
			this.isTargetReached = false;
		}
		if (this.isTargetReached) {
			// Self-consumption would discharge the battery again
			return this.hold("The target is reached. Keeps the energy in the battery");
		}
		// A range, so that self-consumption can charge more from excess solar
		return Decision.of(new Request.PowerRange(battery.id(), NO_LOWER, -period.power()), "Charges for the schedule");
	}

	private Decision hold(String reason) {
		return Decision.of(new Request.PowerRange(this.config.ess_id(), NO_LOWER, 0), reason);
	}

	private Decision noPeriod(String reason) {
		this.enter(null);
		return Decision.none(reason);
	}

	/** Shows the period. Each one looks for its target anew. */
	private void enter(Period period) {
		if (period == null || !period.equals(this.last)) {
			this.isTargetReached = false;
		}
		this.last = period;
		this.channel(ChannelId.ACTIVE_PERIOD).setNextValue(period == null ? "" : period.text());
	}

	/** A tariff period needs less accuracy than the expiry of a command. */
	private boolean isClockGoodEnough() {
		final var clock = this.edgeClock;
		if (clock == null) {
			return false;
		}
		final var set = this.config.maxClockError();
		final var max = Duration.ofSeconds(set >= 1 && set <= HIGHEST_MAX_CLOCK_ERROR ? set : DEFAULT_MAX_CLOCK_ERROR);
		final var status = clock.status();
		return status.isSynchronized() || status.estimatedError().filter(e -> e.compareTo(max) <= 0).isPresent();
	}
}
