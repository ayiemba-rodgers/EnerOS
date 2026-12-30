package io.eneros.edge.modes;

import static io.eneros.edge.control.api.Request.PowerRange.NO_LOWER;
import static io.eneros.edge.control.api.Request.PowerRange.NO_UPPER;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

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

import io.eneros.edge.control.api.Decision;
import io.eneros.edge.control.api.EnerosController;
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
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.controller.api.Controller;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.SymmetricEss;

/**
 * Keeps the power at the utility grid meter within an import and an export limit,
 * by limiting what the Controllers below may do with a battery. See the Detailed
 * Design Document, section 7.3.
 */
@Designate(ocd = GridLimitConfig.class, factory = true)
@Component(//
		name = "EnerOS.Controller.GridLimit", //
		immediate = true, //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		service = { Controller.class, OpenemsComponent.class, Requester.class })
public class GridLimit extends EnerosController {

	static final int NO_LIMIT = -1;
	/** A battery sets its power in steps, so the grid can stay a little beside the limit. */
	static final int TOLERANCE = 100;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		LIMIT_EXCEEDED(Doc.of(Level.WARNING) //
				.text("The battery cannot keep the utility grid within its limits"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(GridLimit.class);
	private final LongSupplier clock;
	private final Arrivals ofMeter = new Arrivals();
	private final Arrivals ofBattery = new Arrivals();
	private volatile GridLimitConfig config;
	/** The power that would bring the grid to 0 W, or null if it is not known yet. */
	private Integer required;
	/** The grid power that was used for it. */
	private int usedGridPower;
	/** Since when a limit has been exceeded, or null. */
	private Long exceededSince;
	private boolean isWarning;

	@Reference
	ComponentManager componentManager;
	@Reference
	SetpointRequests setpointRequests;
	@Reference
	ChannelQuality quality;
	@Reference
	UtilityGrid utilityGrid;

	public GridLimit() {
		this(System::nanoTime);
	}

	GridLimit(LongSupplier clock) {
		super(ChannelId.values());
		this.clock = clock;
	}

	@Activate
	void activate(ComponentContext context, GridLimitConfig config) {
		this.config = config;
		super.activate(context, config.id(), config.alias(), config.enabled(), config.mode());
		this.watchLimits(null);
	}

	@Modified
	synchronized void modified(ComponentContext context, GridLimitConfig config) {
		this.config = config;
		super.modified(context, config.id(), config.alias(), config.enabled(), config.mode());
		// In manual mode and off, the limits are not kept, so old values must not count
		this.forget();
	}

	@Override
	@Deactivate
	protected synchronized void deactivate() {
		this.ofMeter.close();
		this.ofBattery.close();
		super.deactivate();
	}

	@Override
	protected SetpointRequests setpointRequests() {
		return this.setpointRequests;
	}

	@Override
	protected Decision manual() {
		final var config = this.config;
		return Decision.of(
				new Request.PowerRange(config.ess_id(), config.manualMinPower(), config.manualMaxPower()),
				"Fixed range of the settings");
	}

	@Override
	protected synchronized Decision automatic() throws OpenemsNamedException {
		final var config = this.config;
		if (config.importLimit() < 0 && config.exportLimit() < 0) {
			return this.nothing("No limit is set");
		}
		final ManagedSymmetricEss battery = this.componentManager.getComponent(config.ess_id());
		final var mode = battery.getGridMode();
		if (mode == GridMode.OFF_GRID || mode == GridMode.OFF_GRID_GENSET) {
			return this.nothing("The site is off-grid");
		}
		final var grid = this.utilityGrid.state();
		if (grid.condition() == Condition.ABSENT) {
			return this.nothing(grid.reason());
		}
		if (!grid.isUsable()) {
			this.forget();
			return this.noCharging(grid.reason());
		}
		final int gridPower = grid.meter().getActivePower().getOrError();
		this.watchLimits(gridPower);
		if (!this.isValid(battery)) {
			this.forgetValues();
			return this.noCharging("The battery sends no valid power");
		}

		this.ofMeter.watch(grid.meter().getActivePowerChannel());
		this.ofBattery.watch(battery.getActivePowerChannel());
		if (this.required != null && gridPower == this.usedGridPower) {
			// The meter can repeat an old value, which does not add up with a new one of the
			// battery. The grid would then swing
			this.ofMeter.reset();
		}
		if (this.ofMeter.hasArrived() && this.ofBattery.hasArrived()) {
			this.ofMeter.reset();
			this.ofBattery.reset();
			this.required = gridPower + battery.getActivePower().getOrError();
			this.usedGridPower = gridPower;
		}
		if (this.required == null) {
			return this.noCharging("Waiting for new values");
		}
		final var lower = config.importLimit() < 0 ? NO_LOWER : this.required - config.importLimit();
		final var upper = config.exportLimit() < 0 ? NO_UPPER : this.required + config.exportLimit();
		return Decision.of(new Request.PowerRange(battery.id(), lower, upper),
				lower > 0 ? "The import limit needs the battery to discharge"
						: upper < 0 ? "The export limit needs the battery to charge" : "The site is within its limits");
	}

	private boolean isValid(ManagedSymmetricEss battery) {
		return this.quality.of(new ChannelAddress(battery.id(), SymmetricEss.ChannelId.ACTIVE_POWER.id()))
				.orElse(null) == Quality.VALID;
	}

	private Decision nothing(String reason) {
		this.forget();
		return Decision.none(reason);
	}

	/**
	 * The grid can be there, so charging could exceed the import limit. Discharging
	 * stays possible: the meter can also be silent because the grid has failed, and
	 * the battery must then supply the load.
	 */
	private Decision noCharging(String reason) {
		if (this.config.importLimit() < 0) {
			return Decision.none(reason); // charging cannot exceed an export limit
		}
		return Decision.of(new Request.PowerRange(this.config.ess_id(), 0, NO_UPPER), reason + ". No charging");
	}

	private void forget() {
		this.forgetValues();
		this.watchLimits(null);
	}

	/** Old values must not count when the Controller starts again. */
	private void forgetValues() {
		this.required = null;
		this.ofMeter.reset();
		this.ofBattery.reset();
	}

	/** Takes the grid power, or null if it is not known or no limit applies. */
	private void watchLimits(Integer gridPower) {
		final var config = this.config;
		final var isExceeded = gridPower != null
				&& (config.importLimit() >= 0 && gridPower > (long) config.importLimit() + TOLERANCE
						|| config.exportLimit() >= 0 && gridPower < -(long) config.exportLimit() - TOLERANCE);
		if (!isExceeded) {
			this.exceededSince = null;
		} else if (this.exceededSince == null) {
			this.exceededSince = this.clock.getAsLong();
		}
		final var isWarning = isExceeded && this.clock.getAsLong() - this.exceededSince >= TimeUnit.SECONDS
				.toNanos(config.warningDelay());
		if (isWarning && !this.isWarning) {
			this.log.warn("[{}] The battery cannot keep the utility grid within its limits. Grid power: {} W",
					config.id(), gridPower);
		} else if (!isWarning && this.isWarning) {
			this.log.info("[{}] {}", config.id(), gridPower == null ? "The limits of the utility grid are not checked now"
					: "The utility grid is within its limits again");
		}
		this.isWarning = isWarning;
		this.channel(ChannelId.LIMIT_EXCEEDED).setNextValue(isWarning);
	}
}
