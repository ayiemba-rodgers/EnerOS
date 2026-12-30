package io.eneros.edge.control;

import static io.openems.edge.common.type.Phase.SingleOrAllPhase.ALL;
import static io.openems.edge.ess.power.api.Pwr.ACTIVE;
import static io.openems.edge.ess.power.api.Relationship.GREATER_OR_EQUALS;
import static io.openems.edge.ess.power.api.Relationship.LESS_OR_EQUALS;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.control.api.Outcome;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;
import io.eneros.edge.control.api.SetpointRequests;
import io.eneros.edge.limits.api.HardwareLimits;
import io.eneros.edge.limits.api.LimitState;
import io.openems.common.channel.Level;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.ChannelAddress;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.WriteChannel;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;
import io.openems.edge.controller.api.Controller;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.scheduler.api.Scheduler;

/**
 * Gives each controlled asset one effective setpoint in each control cycle: the
 * first request in the order of the Scheduler. It records the overridden requests
 * and checks the order. See the Detailed Design Document, section 8.
 */
@Component(name = "EnerOS.Control", immediate = true, property = { "enabled=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_BEFORE_CONTROLLERS,
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_CONTROLLERS,
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_WRITE })
public class Control extends AbstractOpenemsComponent implements OpenemsComponent, SetpointRequests, EventHandler {

	static final String ID = "_enerosControl";

	/** Components start one after the other, so a fault counts only after some cycles. */
	static final int CYCLES_UNTIL_FAULT = 30;
	/** An OpenEMS Controller writes a relay only when it differs, so not in every cycle. */
	private static final long OTHER_WRITER_NANOS = TimeUnit.MINUTES.toNanos(1);

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		ORDER_NOT_VALID(Doc.of(Level.WARNING) //
				.text("The Controllers do not run in one order that is set. The log names the reason")),
		WRITTEN_BY_OTHER(Doc.of(Level.WARNING) //
				.text("An asset of an EnerOS Controller is also written by another Controller or interface")),
		OVERRIDDEN_REQUESTS(Doc.of(OpenemsType.INTEGER) //
				.text("Number of requests that were overridden in the last control cycle")),
		EFFECTIVE_SETPOINTS(Doc.of(OpenemsType.STRING) //
				.text("The effective setpoint of each asset, and the Controller that set it")),
		CONFLICTS(Doc.of(OpenemsType.STRING) //
				.text("The overridden requests, and the Controller that overrode each"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(Control.class);
	private final LongSupplier clock;
	private final Map<String, Target> targets = new TreeMap<>();
	private final Map<String, String> lastActive = new HashMap<>();
	private final Map<String, Long> writtenByOther = new HashMap<>();
	private Order order = new Order(List.of(), List.of());
	private List<Requester> requesters = List.of();
	private List<String> shownFaults = List.of();
	private int cyclesWithFaults;
	private boolean isOpen;

	@Reference
	ComponentManager componentManager;
	@Reference(policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY, cardinality = ReferenceCardinality.OPTIONAL)
	volatile HardwareLimits limits;

	public Control() {
		this(System::nanoTime);
	}

	Control(LongSupplier clock) {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
		this.clock = clock;
	}

	@Activate
	private void activate(ComponentContext context) {
		super.activate(context, ID, "EnerOS Control", true);
		this.log.info("Each controlled asset gets the first request in the order of the Controllers");
	}

	@Override
	@Deactivate
	protected synchronized void deactivate() {
		this.targets.values().forEach(Control::close);
		this.targets.clear();
		super.deactivate();
	}

	private static void close(Target target) {
		if (target instanceof ChannelTarget channel) {
			channel.close();
		}
	}

	// ---- requests ----

	@Override
	public synchronized void submit(Requester requester, List<Request> requests) throws OpenemsNamedException {
		if (!this.isOpen) {
			throw new OpenemsException("Requests are taken only while the Scheduler runs");
		}
		for (var request : requests) {
			this.targetOf(request).add(new Entry(requester, request));
		}
	}

	private Target targetOf(Request request) throws OpenemsNamedException {
		final var name = request.target();
		final var known = this.targets.get(name);
		if (request instanceof Request.ChannelValue) {
			final Channel<?> channel = this.componentManager.getChannel(ChannelAddress.fromString(name));
			if (!(channel instanceof WriteChannel<?> write)) {
				throw new OpenemsException(name + " cannot be written");
			}
			if (known instanceof ChannelTarget target && target.isFor(write)) {
				return target;
			}
			if (known != null) {
				close(known); // the device was started again
			}
			return this.put(name, new ChannelTarget(write));
		}
		if (!(this.componentManager.getComponent(name) instanceof ManagedSymmetricEss)) {
			throw new OpenemsException(name + " is not a battery that can be controlled");
		}
		return known != null ? known : this.put(name, new BatteryTarget(new Battery(name)));
	}

	private Target put(String name, Target target) {
		this.targets.put(name, target);
		return target;
	}

	private final class Battery implements BatteryTarget.Battery {
		private final String id;

		private Battery(String id) {
			this.id = id;
		}

		/** The device can be started again at any time. */
		private ManagedSymmetricEss ess() throws OpenemsNamedException {
			return Control.this.componentManager.getComponent(this.id);
		}

		@Override
		public BatteryTarget.Range possible() throws OpenemsNamedException {
			final var ess = this.ess();
			final var min = ess.getPower().getMinPower(ess, ALL, ACTIVE);
			return new BatteryTarget.Range(min, Math.max(min, ess.getPower().getMaxPower(ess, ALL, ACTIVE)));
		}

		/** Without hardware limits, a battery at 0 W cannot be told from a Controller that set 0 W. */
		@Override
		public boolean isHeld() throws OpenemsNamedException {
			final var possible = this.possible();
			final var service = Control.this.limits;
			final var range = service == null ? null : service.powerOf(this.id).orElse(null);
			return possible.min() == 0 && possible.max() == 0
					&& (range == null || range.min() == 0 && range.max() == 0);
		}

		@Override
		public void set(int watt, boolean isClosedLoop) throws OpenemsNamedException {
			if (isClosedLoop) {
				this.ess().setActivePowerEqualsWithFilter(watt);
			} else {
				this.ess().setActivePowerEqualsWithoutFilter(watt);
			}
		}

		@Override
		public void limit(String by, int lower, int upper) throws OpenemsNamedException {
			final var ess = this.ess();
			ess.addPowerConstraint(by, ALL, ACTIVE, GREATER_OR_EQUALS, lower);
			ess.addPowerConstraint(by, ALL, ACTIVE, LESS_OR_EQUALS, upper);
		}

		@Override
		public Integer setpoint() {
			try {
				return this.ess().getDebugSetActivePowerChannel().getNextValue().get();
			} catch (OpenemsNamedException e) {
				return null; // the battery was removed in this cycle
			}
		}
	}

	// ---- control cycle ----

	/** A fault here must never stop the control cycle. */
	@Override
	public void handleEvent(Event event) {
		try {
			switch (event.getTopic()) {
			case EdgeEventConstants.TOPIC_CYCLE_BEFORE_CONTROLLERS -> this.beforeControllers();
			case EdgeEventConstants.TOPIC_CYCLE_AFTER_CONTROLLERS -> this.afterControllers();
			case EdgeEventConstants.TOPIC_CYCLE_AFTER_WRITE -> this.afterWrite();
			}
		} catch (RuntimeException e) {
			this.log.error("The requests of the Controllers cannot be processed: {}", e.toString());
		}
	}

	synchronized void beforeControllers() {
		this.targets.values().forEach(Target::startCycle);
		this.isOpen = true;
		final var components = this.componentManager.getEnabledComponents();
		this.requesters = components.stream().filter(Requester.class::isInstance).map(Requester.class::cast).toList();
		this.order = Order.of(
				components.stream().filter(Scheduler.class::isInstance).map(Scheduler.class::cast)
						.sorted(Comparator.comparing(Scheduler::id))
						.map(s -> new Order.Schedule(s.id(), s.serviceFactoryPid(), s.getControllers())).toList(),
				components.stream().filter(Controller.class::isInstance).map(OpenemsComponent::id).toList());
		this.showFaults(this.order.faults());
	}

	private void showFaults(List<String> faults) {
		if (faults.equals(this.shownFaults)) {
			this.cyclesWithFaults = 0;
		} else if (faults.isEmpty() || ++this.cyclesWithFaults >= CYCLES_UNTIL_FAULT) {
			this.cyclesWithFaults = 0;
			this.shownFaults = faults;
			if (faults.isEmpty()) {
				this.log.info("The order of the Controllers is valid again");
			} else {
				this.log.warn("The order of the Controllers is not valid: {}", String.join(". ", faults));
			}
		}
		this.channel(ChannelId.ORDER_NOT_VALID).setNextValue(!this.shownFaults.isEmpty());
	}

	synchronized void afterControllers() {
		this.isOpen = false;
		this.targets.forEach((name, target) -> {
			try {
				target.afterControllers();
			} catch (OpenemsNamedException e) {
				this.log.warn("[{}] The setpoint cannot be written: {}", name, e.getMessage());
			}
		});
	}

	/** OpenEMS has now calculated the power of the batteries. */
	synchronized void afterWrite() {
		final var effective = new TreeSet<String>();
		final var conflicts = new TreeSet<String>();
		final var results = new HashMap<Requester, Result>();
		this.targets.forEach((name, target) -> {
			final var active = target.active();
			for (var entry : target.entries()) {
				final var result = results.computeIfAbsent(entry.by, _ -> new Result());
				if (entry == active) {
					result.isActive = true;
					result.limitState = result.limitState.worse(this.limitStateOf(name, entry));
				}
				if (entry.overriddenBy != null) {
					result.overriddenBy.add(entry.overriddenBy);
					conflicts.add(entry.by.id() + " " + entry.request + " (" + entry.overriddenBy + ")");
				}
			}
			final var by = active == null ? null : active.by.id();
			if (!target.entries().isEmpty()) {
				effective.add(name + "=" + target.effective() + " (" + (by == null ? "no Controller" : by) + ")");
			}
			this.logActive(name, by);
			this.watchOther(name, target);
		});
		for (var requester : this.requesters) {
			final var result = results.getOrDefault(requester, new Result());
			requester.show(new Outcome(this.order.priorityOf(requester.id()), result.isActive, result.limitState,
					String.join(", ", result.overriddenBy)));
		}
		this.channel(ChannelId.EFFECTIVE_SETPOINTS).setNextValue(String.join(", ", effective));
		this.channel(ChannelId.CONFLICTS).setNextValue(String.join(", ", conflicts));
		this.channel(ChannelId.OVERRIDDEN_REQUESTS).setNextValue(conflicts.size());
		this.channel(ChannelId.WRITTEN_BY_OTHER).setNextValue(!this.writtenByOther.isEmpty());
	}

	private static final class Result {
		private boolean isActive;
		private LimitState limitState = LimitState.NORMAL;
		private final TreeSet<String> overriddenBy = new TreeSet<>();
	}

	private LimitState limitStateOf(String target, Entry entry) {
		if (!entry.isLimited) {
			return LimitState.NORMAL;
		}
		final var service = this.limits;
		final var component = target.split("/")[0];
		return LimitState.LIMITED
				.worse(service == null ? LimitState.LIMITED : service.stateOf(component).orElse(LimitState.LIMITED));
	}

	private void logActive(String target, String now) {
		final var before = this.lastActive.put(target, now);
		if (!Objects.equals(before, now)) {
			this.log.info("[{}] The setpoint is now set by {}, before by {}", target,
					now == null ? "no EnerOS Controller" : now, before == null ? "no EnerOS Controller" : before);
		}
	}

	private void watchOther(String name, Target target) {
		if (target instanceof ChannelTarget channel && channel.isWrittenByOther() && !target.entries().isEmpty()) {
			if (this.writtenByOther.put(name, this.clock.getAsLong()) == null) {
				this.log.warn("[{}] The Channel is also written by another Controller or interface", name);
			}
		}
		final var last = this.writtenByOther.get(name);
		if (last != null && this.clock.getAsLong() - last > OTHER_WRITER_NANOS) {
			this.writtenByOther.remove(name);
			this.log.info("[{}] The Channel is not written by another Controller or interface any more", name);
		}
	}

	@Override
	public String debugLog() {
		return this.channel(ChannelId.EFFECTIVE_SETPOINTS).value().asOptional().map(Object::toString)
				.filter(t -> !t.isEmpty()).orElse(null);
	}
}
