package io.eneros.edge.quality;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongSupplier;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.AccessMode;
import io.openems.common.channel.Level;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.StateChannel;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;

/**
 * Gives every Channel that is read from a device a quality state, also the
 * values and site totals that are calculated from it. See the Detailed Design
 * Document, section 9.3.
 */
@Designate(ocd = Config.class)
@Component(name = "EnerOS.ChannelQuality", immediate = true, property = { "enabled=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_PROCESS_IMAGE })
public class QualityCheck extends AbstractOpenemsComponent implements OpenemsComponent, ChannelQuality, EventHandler {

	static final String ID = "_enerosQuality";

	/** Assets can consist of others, for example a cluster of batteries. */
	private static final int MAX_DEPTH = 4;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		UNREACHABLE_DEVICES(Doc.of(OpenemsType.INTEGER) //
				.text("Number of devices from which no usable values arrive")),
		NOT_VALID_CHANNELS(Doc.of(OpenemsType.INTEGER) //
				.text("Number of Channels that are read from a device and are not valid")),
		DEVICE_UNREACHABLE(Doc.of(Level.WARNING) //
				.text("No usable values arrive from at least one device")),
		DEVICE_NOT_CHECKED(Doc.of(Level.WARNING) //
				.text("The quality of at least one asset is not known, because it is not read over Modbus")),
		SETTINGS_NOT_VALID(Doc.of(Level.WARNING) //
				.text("A threshold in the settings is not valid. Its default is used"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(QualityCheck.class);
	private final LongSupplier clock;

	@Reference
	private ComponentManager componentManager;

	private Thresholds thresholds;
	/** By Component-ID. Replaced as a whole when Components come or go. */
	private volatile Map<String, DeviceWatch> watches = Map.of();
	private Set<String> unreachable = Set.of();
	private Set<String> notChecked = Set.of();

	public QualityCheck() {
		this(System::nanoTime);
	}

	QualityCheck(LongSupplier clock) {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
		this.clock = clock;
	}

	@Activate
	private void activate(ComponentContext context, Config config) {
		super.activate(context, ID, "EnerOS Channel quality", true);
		this.use(new Thresholds(config.secondsOfClass(), config.secondsOfChannel()));
		this.log.info("Every value that is read from a device gets a quality state");
	}

	void use(Thresholds thresholds) {
		this.thresholds = thresholds;
		if (!thresholds.faults().isEmpty()) {
			this.log.warn("These thresholds are not valid, so their defaults are used: {}", thresholds.faults());
		}
		this.channel(ChannelId.SETTINGS_NOT_VALID).setNextValue(!thresholds.faults().isEmpty());
	}

	@Override
	@Deactivate
	protected void deactivate() {
		this.watches.values().forEach(DeviceWatch::close);
		this.watches = Map.of();
		super.deactivate();
	}

	// ---- control cycle ----

	@Override
	public void handleEvent(Event event) {
		try {
			this.update(this.componentManager.getEnabledComponents());
		} catch (RuntimeException e) {
			this.log.error("The Channel quality cannot be updated: {}", e.toString());
		}
	}

	/** Follows the Components, and counts the values that are not valid. */
	void update(List<OpenemsComponent> components) {
		final var old = this.watches;
		final var now = new HashMap<String, DeviceWatch>();
		for (var component : components) {
			if (component.id() == null || component == this) {
				continue;
			}
			final var watch = old.get(component.id());
			if (watch != null && watch.component == component) {
				watch.addNewChannels();
				now.put(component.id(), watch);
			} else {
				now.put(component.id(), new DeviceWatch(component, this.clock));
			}
		}
		this.watches = now;
		old.values().stream().filter(w -> now.get(w.component.id()) != w).forEach(DeviceWatch::close);

		final var unreachable = new TreeSet<String>();
		final var notChecked = new TreeSet<String>();
		var notValid = 0;
		for (var watch : now.values()) {
			final var id = watch.component.id();
			if (watch.hasDevice()) {
				if (!watch.isReachable(this.thresholds)) {
					unreachable.add(id);
				}
				for (var channel : watch.channels()) {
					final var quality = watch.quality(channel, this.thresholds);
					if (quality != Quality.VALID && quality != Quality.UNAVAILABLE) {
						notValid++;
					}
				}
			} else if (watch.assetClass != AssetClass.OTHER && this.ofAsset(id, 0).isEmpty()) {
				notChecked.add(id);
			}
		}
		this.report(unreachable, notChecked, notValid);
	}

	private void report(Set<String> unreachable, Set<String> notChecked, int notValid) {
		if (!unreachable.equals(this.unreachable)) {
			if (unreachable.isEmpty()) {
				this.log.info("Usable values arrive from every device again");
			} else {
				this.log.warn("No usable values arrive from {}", unreachable);
			}
		}
		if (!notChecked.equals(this.notChecked) && !notChecked.isEmpty()) {
			this.log.warn("The quality of {} is not known, because they are not read over Modbus", notChecked);
		}
		this.unreachable = unreachable;
		this.notChecked = notChecked;
		this.channel(ChannelId.UNREACHABLE_DEVICES).setNextValue(unreachable.size());
		this.channel(ChannelId.NOT_VALID_CHANNELS).setNextValue(notValid);
		this.channel(ChannelId.DEVICE_UNREACHABLE).setNextValue(!unreachable.isEmpty());
		this.channel(ChannelId.DEVICE_NOT_CHECKED).setNextValue(!notChecked.isEmpty());
	}

	@Override
	public String debugLog() {
		final var unreachable = this.unreachable;
		return unreachable.isEmpty() ? null : "Unreachable:" + String.join(",", unreachable);
	}

	// ---- quality ----

	@Override
	public Optional<Boolean> isReachable(String componentId) {
		return Optional.ofNullable(this.watches.get(componentId)) //
				.filter(DeviceWatch::hasDevice) //
				.map(w -> w.isReachable(this.thresholds));
	}

	@Override
	public Optional<Quality> of(ChannelAddress address) {
		final var watch = this.watches.get(address.getComponentId());
		if (watch == null) {
			return Optional.empty();
		}
		if (SiteTotals.COMPONENT_ID.equals(address.getComponentId())) {
			return this.ofTotal(watch.component, address.getChannelId());
		}
		return this.of(watch, address.getChannelId(), 0);
	}

	private Optional<Quality> of(DeviceWatch watch, String channelId, int depth) {
		if (watch.reads(channelId)) {
			return Optional.of(watch.quality(channelId, this.thresholds));
		}
		final var channel = watch.component._channel(channelId);
		if (channel == null || channel instanceof StateChannel || channelId.equals("State")
				|| channelId.startsWith("_Property")
				|| channel.channelDoc().getAccessMode() == AccessMode.WRITE_ONLY) {
			return Optional.empty(); // not a value of the device
		}
		// A calculated value is as good as the values that it is calculated from
		return this.ofAsset(watch.component.id(), depth) //
				.map(q -> q == Quality.VALID && !channel.value().isDefined() ? Quality.UNAVAILABLE : q);
	}

	/** The state of the control-critical values of an asset. */
	private Optional<Quality> ofAsset(String componentId, int depth) {
		final var watch = this.watches.get(componentId);
		if (watch == null || depth > MAX_DEPTH) {
			return Optional.empty();
		}
		if (watch.hasDevice()) {
			return Optional.of(watch.critical(this.thresholds));
		}
		if (watch.assetClass == AssetClass.OTHER) {
			return Optional.empty();
		}
		// For example a cluster, or a battery with its inverter
		final var parts = this.partsOf(watch.component);
		if (parts.isEmpty()) {
			return Optional.empty();
		}
		return worst(parts.stream().map(p -> this.ofPart(p, depth + 1)).toList());
	}

	/** A part that the settings name and that does not run is a missing part. */
	private Optional<Quality> ofPart(String componentId, int depth) {
		return this.watches.containsKey(componentId) ? this.ofAsset(componentId, depth)
				: Optional.of(Quality.COMMUNICATION_FAILED);
	}

	/** The assets that the settings of a Component name, for example "battery.id". */
	private Set<String> partsOf(OpenemsComponent component) {
		final var result = new HashSet<String>();
		final var context = component.getComponentContext();
		if (context == null) {
			return result;
		}
		final var properties = context.getProperties();
		for (var keys = properties.keys(); keys.hasMoreElements();) {
			final var key = keys.nextElement();
			if (!key.startsWith("ess.") && !key.startsWith("battery") && !key.startsWith("charger")) {
				continue;
			}
			if (key.endsWith(".id") && properties.get(key) instanceof String id && !id.isBlank()) {
				result.add(id);
			} else if (key.endsWith(".ids") && properties.get(key) instanceof String[] ids) {
				for (var id : ids) {
					if (!id.isBlank()) {
						result.add(id);
					}
				}
			}
		}
		result.remove(component.id());
		return result;
	}

	private Optional<Quality> ofTotal(OpenemsComponent sum, String total) {
		final var sources = SiteTotals.sourcesOf(total);
		if (sources == null || sum._channel(total) == null) {
			return Optional.empty();
		}
		final var states = new ArrayList<Optional<Quality>>();
		for (var source : sources) {
			for (var watch : this.watches.values()) {
				if (source.group().has(watch.component)) {
					final var channel = source.channels().stream() //
							.filter(c -> watch.component._channel(c) != null) //
							.findFirst();
					states.add(channel.flatMap(c -> this.of(watch, c, 0)));
				}
			}
		}
		return states.isEmpty() ? Optional.of(Quality.UNAVAILABLE) : worst(states);
	}

	/**
	 * Gets the worst state. If a state is not known, the result is a fault that is
	 * known, or else not known either.
	 */
	static Optional<Quality> worst(List<Optional<Quality>> states) {
		final var worst = states.stream().flatMap(Optional::stream).reduce(Quality::worse);
		final var isAllKnown = states.stream().allMatch(Optional::isPresent);
		return isAllKnown ? worst : worst.filter(q -> q != Quality.VALID);
	}
}
