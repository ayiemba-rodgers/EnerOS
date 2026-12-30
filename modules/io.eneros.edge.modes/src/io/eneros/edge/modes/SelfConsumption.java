package io.eneros.edge.modes;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.Designate;

import io.eneros.edge.control.api.Decision;
import io.eneros.edge.control.api.EnerosController;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;
import io.eneros.edge.control.api.SetpointRequests;
import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.GridMode;
import io.openems.edge.controller.api.Controller;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.SymmetricEss;

/**
 * Keeps the power at the utility grid meter at a target, by charging and
 * discharging a battery. See the Detailed Design Document, section 7.2.
 */
@Designate(ocd = SelfConsumptionConfig.class, factory = true)
@Component(//
		name = "EnerOS.Controller.SelfConsumption", //
		immediate = true, //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		service = { Controller.class, OpenemsComponent.class, Requester.class })
public class SelfConsumption extends EnerosController {

	static final int NOT_SET = -1;

	private final Arrivals ofMeter = new Arrivals();
	private final Arrivals ofBattery = new Arrivals();
	private final Reserve reserve = new Reserve();
	private volatile SelfConsumptionConfig config;
	/** The power that would bring the grid to 0 W, or null if it is not known yet. */
	private Integer required;

	@Reference
	ComponentManager componentManager;
	@Reference
	SetpointRequests setpointRequests;
	@Reference
	ChannelQuality quality;
	@Reference
	UtilityGrid utilityGrid;

	public SelfConsumption() {
		super();
	}

	@Activate
	void activate(ComponentContext context, SelfConsumptionConfig config) {
		this.config = config;
		super.activate(context, config.id(), config.alias(), config.enabled(), config.mode());
	}

	@Modified
	void modified(ComponentContext context, SelfConsumptionConfig config) {
		this.config = config;
		super.modified(context, config.id(), config.alias(), config.enabled(), config.mode());
	}

	@Override
	@Deactivate
	protected void deactivate() {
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
		this.forget();
		return Decision.of(new Request.Power(this.config.ess_id(), this.config.manualPower(), false),
				"Fixed power of the settings");
	}

	@Override
	protected Decision automatic() throws OpenemsNamedException {
		final var config = this.config;
		if (config.reserveSoc() < 0 || config.reserveSoc() > 100) {
			return this.nothing("The reserve is not set");
		}
		final var grid = this.utilityGrid.state();
		if (!grid.isUsable()) {
			return this.nothing(grid.reason());
		}
		final ManagedSymmetricEss battery = this.componentManager.getComponent(config.ess_id());
		if (!this.isValid(battery, SymmetricEss.ChannelId.ACTIVE_POWER)
				|| !this.isValid(battery, SymmetricEss.ChannelId.SOC)) {
			return this.nothing("The battery sends no valid values");
		}
		final var mode = battery.getGridMode();
		if (mode == GridMode.OFF_GRID || mode == GridMode.OFF_GRID_GENSET) {
			return this.nothing("The site is off-grid");
		}

		this.ofMeter.watch(grid.meter().getActivePowerChannel());
		this.ofBattery.watch(battery.getActivePowerChannel());
		// Values from different moments do not add up, and the battery would swing
		if (this.ofMeter.hasArrived() && this.ofBattery.hasArrived()) {
			this.ofMeter.reset();
			this.ofBattery.reset();
			this.required = grid.meter().getActivePower().getOrError() + battery.getActivePower().getOrError();
		}
		// Every cycle needs its own look at the state of charge
		final var isAtReserve = this.reserve.isReached(battery.getSoc().getOrError(), config.reserveSoc(),
				config.reserveDistance());
		if (this.required == null) {
			return Decision.none("Waiting for new values");
		}
		final var power = this.required - config.targetGridPower();
		if (power > 0 && isAtReserve) {
			return Decision.none("The battery is at its reserve");
		}
		return Decision.of(new Request.Power(battery.id(), power, true), power > 0 ? "Discharges for the load"
				: power < 0 ? "Charges from excess power" : "The grid is at its target");
	}

	private boolean isValid(ManagedSymmetricEss battery, SymmetricEss.ChannelId channel) {
		return this.quality.of(new ChannelAddress(battery.id(), channel.id())).orElse(null) == Quality.VALID;
	}

	private Decision nothing(String reason) {
		this.forget();
		return Decision.none(reason);
	}

	/** Old values must not count when the Controller starts again. */
	private void forget() {
		this.required = null;
		this.ofMeter.reset();
		this.ofBattery.reset();
	}
}
