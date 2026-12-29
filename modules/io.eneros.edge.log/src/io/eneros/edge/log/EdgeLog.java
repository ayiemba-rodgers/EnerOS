package io.eneros.edge.log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.LongSupplier;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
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
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.EnumDoc;
import io.openems.edge.common.channel.StateChannel;
import io.openems.edge.common.channel.StateChannelDoc;
import io.openems.edge.common.channel.WriteChannel;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;
import io.openems.edge.scheduler.api.Scheduler;

/**
 * Writes a log entry when a device, the quality of a Channel, a warning, a
 * Controller, or a setpoint changes. OpenEMS does not log most of these. See the
 * Detailed Design Document, section 16.1.
 */
@Designate(ocd = Config.class)
@Component(name = "EnerOS.Log", immediate = true, property = { "enabled=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_WRITE })
public class EdgeLog extends AbstractOpenemsComponent implements OpenemsComponent, EventHandler {

	static final String ID = "_enerosLog";

	/** A Controller counts as failing until it has run this often without a failure. */
	private static final int CYCLES_WITHOUT_FAILURE = 5;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		FAILING_CONTROLLERS(Doc.of(OpenemsType.INTEGER) //
				.text("Number of Controllers that fail")),
		CONTROLLER_FAILS(Doc.of(Level.WARNING) //
				.text("At least one Controller fails. The log names it")),
		NOT_WRITTEN(Doc.of(Level.WARNING) //
				.text("The log files are not written")),
		SITE_NOT_SET(Doc.of(Level.WARNING) //
				.text("The Site-ID is not set, so the log entries do not name the site")),
		SETTINGS_NOT_VALID(Doc.of(Level.WARNING) //
				.text("A setting of the log is not valid. Its default is used"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	/** What is known about a Component from the control cycle before. */
	private static final class Known {
		private final OpenemsComponent component;
		private final Map<Channel<?>, Setpoint> setpoints = new IdentityHashMap<>();
		private final Map<String, Object> states = new HashMap<>();
		private final Map<String, Quality> qualities = new HashMap<>();
		private Boolean isReachable;

		private Known(OpenemsComponent component) {
			this.component = component;
		}

		private void close() {
			this.setpoints.forEach((channel, setpoint) -> ((WriteChannel<?>) channel).getOnSetNextWrites().remove(setpoint));
		}
	}

	private final Logger log;
	private final LongSupplier clock;

	@Reference
	private ComponentManager componentManager;
	@Reference
	private LogFiles files;
	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	private volatile ChannelQuality quality;
	@Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	private volatile List<Scheduler> schedulers = List.of();

	private Map<String, Known> known = Map.of();
	private Map<String, List<String>> controllers = Map.of();
	/** The control cycles since the last failure, by Controller. */
	private final Map<String, Integer> failing = new TreeMap<>();

	public EdgeLog() {
		this(LoggerFactory.getLogger(EdgeLog.class), System::nanoTime);
	}

	EdgeLog(Logger log, LongSupplier clock) {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
		this.log = log;
		this.clock = clock;
	}

	@Activate
	private void activate(ComponentContext context, Config config) {
		super.activate(context, ID, "EnerOS Log", true);
		this.log.info("Changes of devices, Controllers, and setpoints are logged");
	}

	@Modified
	private void modified(ComponentContext context, Config config) {
		super.modified(context, ID, "EnerOS Log", true);
	}

	@Override
	@Deactivate
	protected synchronized void deactivate() {
		this.known.values().forEach(Known::close);
		this.known = Map.of();
		super.deactivate();
	}

	// ---- control cycle ----

	/** A fault here must never stop the control cycle. */
	@Override
	public void handleEvent(Event event) {
		try {
			final var settings = this.files.settings();
			this.channel(ChannelId.NOT_WRITTEN).setNextValue(this.files.fault() != null);
			this.channel(ChannelId.SITE_NOT_SET).setNextValue(settings.siteId().isEmpty());
			this.channel(ChannelId.SETTINGS_NOT_VALID).setNextValue(!settings.isValid());
			this.controllersFail(this.files.takeFailures());
			this.schedulers(this.schedulers);
			this.components(this.componentManager.getEnabledComponents(), this.quality);
		} catch (RuntimeException e) {
			this.log.error("The changes of this control cycle cannot be logged: {}", e.toString());
		}
	}

	void controllersFail(Map<String, String> failures) {
		failures.forEach((id, reason) -> {
			if (this.failing.put(id, 0) == null) {
				this.log.warn("[{}] The Controller fails: {}", id, reason);
			}
		});
		this.failing.entrySet().removeIf(controller -> {
			if (failures.containsKey(controller.getKey())) {
				return false;
			}
			controller.setValue(controller.getValue() + 1);
			if (controller.getValue() < CYCLES_WITHOUT_FAILURE) {
				return false;
			}
			this.log.info("[{}] The Controller does not fail any more", controller.getKey());
			return true;
		});
		this.channel(ChannelId.FAILING_CONTROLLERS).setNextValue(this.failing.size());
		this.channel(ChannelId.CONTROLLER_FAILS).setNextValue(!this.failing.isEmpty());
	}

	void schedulers(List<Scheduler> schedulers) {
		final var now = new TreeMap<String, List<String>>();
		for (var scheduler : schedulers) {
			now.put(scheduler.id(), List.copyOf(scheduler.getControllers()));
		}
		now.forEach((id, controllers) -> {
			if (!controllers.equals(this.controllers.get(id))) {
				this.log.info("[{}] The Controllers run in this order: {}", id, controllers);
			}
		});
		this.controllers = now;
	}

	synchronized void components(List<OpenemsComponent> components, ChannelQuality quality) {
		final var old = this.known;
		final var now = new HashMap<String, Known>();
		for (var component : components) {
			final var id = component.id();
			if (id == null) {
				continue;
			}
			final var before = old.get(id);
			now.put(id, before != null && before.component == component ? before : new Known(component));
		}
		this.known = now;
		old.forEach((id, k) -> {
			if (now.get(id) != k) {
				k.close();
			}
		});
		for (var k : now.values()) {
			if (quality != null) {
				this.quality(k, quality);
			}
			for (var channel : k.component.channels()) {
				this.channel(k, channel);
			}
		}
	}

	// ---- devices ----

	private void quality(Known k, ChannelQuality quality) {
		final var id = k.component.id();
		final var isReachable = quality.isReachable(id).orElse(null);
		if (isReachable == null) {
			return; // it does not read a device itself
		}
		if (k.isReachable != null && !k.isReachable.equals(isReachable)) {
			if (isReachable) {
				this.log.info("[{}] The device can be reached again", id);
			} else {
				this.log.warn("[{}] The device cannot be reached", id);
			}
		}
		k.isReachable = isReachable;

		final var changes = new TreeMap<String, List<String>>();
		var all = 0;
		for (var channel : k.component.channels()) {
			if (channel.channelDoc().getAccessMode() == AccessMode.WRITE_ONLY) {
				continue;
			}
			final var name = channel.channelId().id();
			final var state = quality.of(channel.address()).orElse(null);
			if (state == null) {
				continue;
			}
			all++;
			final var before = k.qualities.put(name, state);
			if (before != null && before != state) {
				changes.computeIfAbsent(before + " to " + state, _ -> new ArrayList<>()).add(name);
			}
		}
		for (var change : changes.entrySet()) {
			final var names = change.getValue().stream().sorted().toList();
			this.log.info("[{}] The quality changed from {} for {}", id, change.getKey(),
					names.size() == all ? "all " + all + " Channels" : names.size() + " of " + all + " Channels: " + names);
		}
	}

	// ---- Channels ----

	private void channel(Known k, Channel<?> channel) {
		if (channel instanceof WriteChannel<?> write) {
			this.setpoint(k, write);
		} else if (channel instanceof StateChannel state) {
			this.state(k, state);
		} else if (channel.channelDoc() instanceof EnumDoc) {
			this.enumeration(k, channel);
		}
	}

	private void state(Known k, StateChannel channel) {
		if (!(channel.channelDoc() instanceof StateChannelDoc doc) || doc.getLevel() == Level.OK) {
			return;
		}
		final var isOn = channel.value().orElse(false);
		final var before = k.states.put(channel.channelId().id(), isOn);
		if (isOn && !Boolean.TRUE.equals(before)) {
			final var text = doc.getText().isBlank() ? "" : ": " + doc.getText();
			if (doc.getLevel() == Level.INFO) {
				this.log.info("[{}] INFO {}{}", k.component.id(), channel.address(), text);
			} else {
				this.log.warn("[{}] {} {}{}", k.component.id(), doc.getLevel(), channel.address(), text);
			}
		} else if (!isOn && Boolean.TRUE.equals(before)) {
			this.log.info("[{}] {} {} has ended", k.component.id(), doc.getLevel(), channel.address());
		}
	}

	private void enumeration(Known k, Channel<?> channel) {
		final var name = channel.channelId().id();
		if (name.equals("State") || name.startsWith("_Property")) {
			return; // the sum of the warnings, and the settings
		}
		final var now = channel.value().asOptionString();
		final var before = k.states.put(name, now);
		if (before != null && !before.equals(now)) {
			this.log.info("[{}] {} changed from {} to {}", k.component.id(), channel.address(), before, now);
		}
	}

	/**
	 * A Channel that a driver or a guard listens to leads to a device. The guard of
	 * the hardware limits takes this listener over and gives it only allowed values.
	 */
	private void setpoint(Known k, WriteChannel<?> channel) {
		var setpoint = k.setpoints.get(channel);
		if (setpoint == null) {
			if (channel.getOnSetNextWrites().isEmpty()) {
				return;
			}
			setpoint = new Setpoint(channel.address().toString());
			listen(channel, setpoint);
			k.setpoints.put(channel, setpoint);
		}
		setpoint.update(this.clock.getAsLong()).ifPresent(text -> this.log.info("[{}] {}", k.component.id(), text));
	}

	/** The listener takes values of every type. */
	@SuppressWarnings("unchecked")
	private static void listen(WriteChannel<?> channel, Setpoint setpoint) {
		((WriteChannel<Object>) channel).onSetNextWrite(setpoint);
	}

	@Override
	public String debugLog() {
		final var failing = this.failing.keySet();
		return failing.isEmpty() ? null : "Failing:" + String.join(",", failing);
	}
}
