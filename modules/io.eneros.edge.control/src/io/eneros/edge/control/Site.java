package io.eneros.edge.control;

import java.io.IOException;
import java.util.Hashtable;

import org.osgi.framework.Constants;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.control.api.UtilityGrid;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.Level;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.MeterType;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;
import io.openems.edge.meter.api.ElectricityMeter;

/**
 * Records the grid connection of the site, and gives every Controller the same
 * utility grid meter. There is one on each Edge. See the Detailed Design Document,
 * section 7.6.
 */
@Designate(ocd = SiteConfig.class)
@Component(name = Site.PID, immediate = true, property = { "enabled=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_BEFORE_CONTROLLERS })
public class Site extends AbstractOpenemsComponent implements OpenemsComponent, UtilityGrid, EventHandler {

	static final String PID = "EnerOS.Site";
	static final String ID = "_enerosSite";

	private static final int MILLIVOLT = 1000;
	/** A meter can show some watts without a load. */
	private static final int NO_LOAD = 100;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		SETTINGS_NOT_VALID(Doc.of(Level.WARNING) //
				.text("The grid connection or the utility grid meter is not set correctly. The log names the reason")),
		UTILITY_GRID_USABLE(Doc.of(OpenemsType.BOOLEAN) //
				.text("The Controllers can use the power of the utility grid meter")),
		REASON(Doc.of(OpenemsType.STRING) //
				.text("Why the power of the utility grid meter cannot be used"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(Site.class);
	private volatile SiteConfig config;
	private volatile State state = State.unknown("The utility grid is not read yet");
	private String shownReason = "";
	private boolean isShownAsFault;
	private int cyclesWithFault;

	@Reference
	ComponentManager componentManager;
	@Reference
	ChannelQuality quality;
	@Reference
	ConfigurationAdmin configurationAdmin;

	public Site() {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
	}

	@Activate
	private void activate(ComponentContext context, SiteConfig config) {
		this.config = config;
		super.activate(context, ID, "EnerOS Site", true);
		if (context.getProperties().get(Constants.SERVICE_PID) == null) {
			this.createSettings();
		}
	}

	@Modified
	private void modified(ComponentContext context, SiteConfig config) {
		this.apply(config);
		super.modified(context, ID, "EnerOS Site", true);
	}

	void apply(SiteConfig config) {
		this.config = config;
	}

	@Override
	@Deactivate
	protected void deactivate() {
		super.deactivate();
	}

	/**
	 * Creates the settings file with nothing set. Without a file, OpenEMS refuses the
	 * first change of the settings.
	 */
	private void createSettings() {
		final var settings = new Hashtable<String, Object>();
		settings.put("id", ID);
		settings.put("gridConnection", GridConnection.NOT_SET.name());
		settings.put("gridMeter.id", "");
		try {
			this.configurationAdmin.getConfiguration(PID, null).update(settings);
		} catch (IOException e) {
			this.log.warn("The settings of the site cannot be created: {}", e.getMessage());
		}
	}

	// ---- control cycle ----

	/** A fault here must never stop the control cycle. */
	@Override
	public void handleEvent(Event event) {
		try {
			this.update();
		} catch (RuntimeException e) {
			this.state = State.unknown("The utility grid cannot be read");
			this.log.error("The utility grid cannot be read: {}", e.toString());
		}
	}

	@Override
	public State state() {
		return this.state;
	}

	/** The meter is looked up in every cycle, because it can be started again at any time. */
	void update() {
		final var config = this.config;
		final var fault = this.faultOf(config);
		if (fault != null) {
			this.state = State.unknown(fault);
		} else if (config.gridConnection() == GridConnection.NO) {
			this.state = State.absent("The site has no grid connection");
		} else if (this.isOnGenerator(config)) {
			this.state = State.absent("The site is on the generator");
		} else {
			this.state = this.read(this.meterOf(config), config.minGridVoltage());
		}
		this.show(fault != null);
	}

	/** Returns what is wrong with the settings, or null. */
	private String faultOf(SiteConfig config) {
		if (config.gridConnection() == GridConnection.NOT_SET) {
			return "The grid connection of the site is not set";
		}
		if (config.gridConnection() == GridConnection.NO) {
			return null;
		}
		if (config.gridMeter_id().isBlank()) {
			return "The utility grid meter is not set";
		}
		final var component = this.componentOf(config.gridMeter_id());
		if (component == null) {
			return "The utility grid meter " + config.gridMeter_id() + " does not run";
		}
		if (!(component instanceof ElectricityMeter meter)) {
			return config.gridMeter_id() + " is set as the utility grid meter, but it is not a meter";
		}
		if (meter.getMeterType() == MeterType.GRID_GENSET) {
			return config.gridMeter_id() + " is set as the utility grid meter, but it is a generator meter";
		}
		final var generator = config.generatorMeter_id();
		if (!generator.isBlank()
				&& !(this.componentOf(generator) instanceof ElectricityMeter m && m.getMeterType() == MeterType.GRID_GENSET)) {
			return generator + " is set as the generator meter, but no generator meter with this ID runs";
		}
		return null;
	}

	private OpenemsComponent componentOf(String id) {
		return this.componentManager.getEnabledComponents().stream() //
				.filter(c -> c.id().equals(id)).findFirst().orElse(null);
	}

	private ElectricityMeter meterOf(SiteConfig config) {
		return this.componentOf(config.gridMeter_id()) instanceof ElectricityMeter meter ? meter : null;
	}

	/**
	 * When the utility grid is back, a transfer switch waits before it leaves the
	 * generator. The utility grid meter then has voltage and reads a valid 0 W.
	 */
	private boolean isOnGenerator(SiteConfig config) {
		return !config.generatorMeter_id().isBlank()
				&& this.componentOf(config.generatorMeter_id()) instanceof ElectricityMeter generator
				&& this.isValid(generator, ElectricityMeter.ChannelId.ACTIVE_POWER)
				&& Math.abs(generator.getActivePower().orElse(0)) > NO_LOAD;
	}

	private State read(ElectricityMeter meter, int minVoltage) {
		if (meter == null) {
			return State.unknown("The utility grid meter does not run"); // stopped just now
		}
		if (!this.isValid(meter, ElectricityMeter.ChannelId.ACTIVE_POWER)) {
			return State.unknown("The utility grid meter sends no valid power");
		}
		if (minVoltage > 0) {
			final var voltage = meter.getVoltage().get();
			if (voltage == null) {
				return State.unknown("The utility grid meter sends no voltage");
			}
			// On the generator side of a transfer switch, this meter reads a valid 0 W
			if (voltage < (long) minVoltage * MILLIVOLT) {
				return State.absent("The utility grid has no voltage");
			}
		}
		return State.usable(meter);
	}

	private boolean isValid(ElectricityMeter meter, ElectricityMeter.ChannelId channel) {
		return this.quality.of(new ChannelAddress(meter.id(), channel.id())).orElse(null) == Quality.VALID;
	}

	private void show(boolean isFault) {
		// Meters start after this component, so a fault counts only after some cycles
		this.cyclesWithFault = isFault ? Math.min(this.cyclesWithFault + 1, Control.CYCLES_UNTIL_FAULT) : 0;
		final var isShown = this.cyclesWithFault >= Control.CYCLES_UNTIL_FAULT;
		final var reason = this.state.reason();
		if (isShown && !(this.isShownAsFault && reason.equals(this.shownReason))) {
			this.log.warn("The settings of the site are not valid: {}", reason);
		} else if (!isFault && !reason.equals(this.shownReason)) {
			this.log.info("{}", reason.isEmpty() ? "The power of the utility grid meter can be used" : reason);
		}
		if (isShown || !isFault) {
			this.shownReason = reason;
			this.isShownAsFault = isShown;
		}
		this.channel(ChannelId.SETTINGS_NOT_VALID).setNextValue(isShown);
		this.channel(ChannelId.UTILITY_GRID_USABLE).setNextValue(this.state.isUsable());
		this.channel(ChannelId.REASON).setNextValue(reason);
	}
}
