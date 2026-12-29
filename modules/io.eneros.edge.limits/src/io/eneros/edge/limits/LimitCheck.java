package io.eneros.edge.limits;

import static io.openems.edge.common.type.Phase.SingleOrAllPhase.ALL;
import static io.openems.edge.ess.power.api.Pwr.ACTIVE;
import static io.openems.edge.ess.power.api.Relationship.GREATER_OR_EQUALS;
import static io.openems.edge.ess.power.api.Relationship.LESS_OR_EQUALS;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.stream.Stream;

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

import com.google.gson.JsonObject;

import io.eneros.edge.limits.api.HardwareLimits;
import io.eneros.edge.limits.api.LimitState;
import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.OpenemsConstants;
import io.openems.common.channel.Level;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.base.GenericJsonrpcResponseSuccess;
import io.openems.common.session.Role;
import io.openems.common.types.ChannelAddress;
import io.openems.common.utils.JsonUtils;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.WriteChannel;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;
import io.openems.edge.common.jsonapi.ComponentJsonApi;
import io.openems.edge.common.jsonapi.EdgeGuards;
import io.openems.edge.common.jsonapi.EdgeKeys;
import io.openems.edge.common.jsonapi.JsonApiBuilder;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.MetaEss;
import io.openems.edge.pvinverter.api.ManagedSymmetricPvInverter;

/**
 * Keeps every setpoint within the hardware limits. It is not a Controller, so it
 * does not depend on the order of the Scheduler. See the Detailed Design
 * Document, section 8.5.
 */
@Component(name = "EnerOS.HardwareLimits", immediate = true, property = { "enabled=true",
		"eneros.limits=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_BEFORE_CONTROLLERS,
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_AFTER_CONTROLLERS })
public class LimitCheck extends AbstractOpenemsComponent
		implements OpenemsComponent, HardwareLimits, ComponentJsonApi, EventHandler {

	static final String ID = "_enerosLimits";
	static final String RELEASE = "enerosReleaseTrip";
	static final String POWER_LIMIT = "ActivePowerLimit";
	private static final String SOC = "Soc";

	private static final int MAX_REASON = 500;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		TRIPPED_ASSETS(Doc.of(io.openems.common.types.OpenemsType.INTEGER) //
				.text("Number of trips that wait for their release")),
		ASSET_WITHOUT_LIMITS(Doc.of(Level.WARNING) //
				.text("At least one battery or solar inverter that can be controlled has no hardware limits")),
		LIMIT_FAILED(Doc.of(Level.FAULT) //
				.text("The limits of at least one battery could not be given to the power solver")),
		TRIPS_NOT_STORED(Doc.of(Level.FAULT) //
				.text("The trips cannot be read or stored. A restart could release an asset"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(LimitCheck.class);
	private final LongSupplier clock;
	private final Map<String, OpenemsComponent> devices = new ConcurrentHashMap<>();
	private final Map<String, Limit> limits = new ConcurrentHashMap<>();
	private final Map<Address, Guard<?>> guards = new ConcurrentHashMap<>();
	private final Map<Address, Switch> switches = new ConcurrentHashMap<>();
	/** By the ID of their limit. Also holds trips of limits that are not configured now. */
	private final Map<String, TripStore.Trip> trips = new ConcurrentHashMap<>();
	/** The state of each limit in the running control cycle. */
	private final Map<String, LimitState> states = new ConcurrentHashMap<>();
	private volatile Map<String, LimitState> lastStates = Map.of();
	private volatile Map<String, PowerRange> ranges = Map.of();

	private TripStore store;
	private boolean isEveryTripHeld;
	private Set<String> withoutLimits = Set.of();
	private Set<String> failed = Set.of();

	@Reference(policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY, cardinality = ReferenceCardinality.OPTIONAL)
	volatile ChannelQuality quality;

	public LimitCheck() {
		this(System::nanoTime);
	}

	LimitCheck(LongSupplier clock) {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
		this.clock = clock;
	}

	@Activate
	private void activate(ComponentContext context) {
		super.activate(context, ID, "EnerOS Hardware limits", true);
		this.open(new TripStore(Path.of(OpenemsConstants.getOpenemsDataDir(), "eneros", "limits")));
		this.log.info("Setpoints are kept within the configured hardware limits");
	}

	/** Reads the trips before the first control cycle. */
	synchronized void open(TripStore store) {
		this.store = store;
		try {
			this.trips.putAll(store.read());
			if (!this.trips.isEmpty()) {
				this.log.warn("These trips still wait for their release: {}", this.trips.keySet());
			}
		} catch (IOException e) {
			this.log.error("The stored trips cannot be read, so every asset with a trip limit is stopped: {}",
					e.toString());
			this.isEveryTripHeld = true;
			this.channel(ChannelId.TRIPS_NOT_STORED).setNextValue(true);
			this.all(Limit.OfTrip.class).forEach(this::holdIfUnknown);
		}
		this.attachGuards();
	}

	@Override
	@Deactivate
	protected void deactivate() {
		this.guards.values().forEach(Guard::remove);
		this.guards.clear();
		super.deactivate();
	}

	// ---- assets and limits ----

	@Reference(policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY, cardinality = ReferenceCardinality.MULTIPLE, target = "(&(enabled=true)(!(eneros.limits=true))(!(service.factoryPid=EnerOS.Limit.*)))")
	synchronized void bindDevice(OpenemsComponent device) {
		if (device.id() != null && device != this) {
			this.devices.put(device.id(), device);
			this.attachGuards();
		}
	}

	synchronized void unbindDevice(OpenemsComponent device) {
		if (device.id() != null && this.devices.remove(device.id(), device)) {
			this.guards.keySet().removeIf(a -> a.component().equals(device.id()));
		}
	}

	@Reference(policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY, cardinality = ReferenceCardinality.MULTIPLE, target = "(enabled=true)")
	synchronized void bindLimit(Limit limit) {
		this.limits.put(limit.id(), limit);
		if (limit instanceof Limit.OfTrip trip && this.isEveryTripHeld) {
			this.holdIfUnknown(trip);
		}
		this.attachGuards();
	}

	synchronized void unbindLimit(Limit limit) {
		this.limits.remove(limit.id(), limit);
	}

	private <T extends Limit> Stream<T> all(Class<T> type) {
		return this.limits.values().stream().filter(type::isInstance).map(type::cast);
	}

	private Set<Address> guarded() {
		final var result = new TreeSet<Address>(java.util.Comparator.comparing(Address::toString));
		this.all(Limit.OfSetpoint.class).forEach(l -> result.add(l.values().channel()));
		this.all(Limit.OfSwitch.class).forEach(l -> result.add(l.values().channel()));
		this.all(Limit.OfTrip.class).forEach(l -> result.addAll(l.values().blocked()));
		return result;
	}

	private io.openems.edge.common.channel.Channel<?> channelOf(Address address) {
		final var device = this.devices.get(address.component());
		return device == null ? null : device._channel(address.channel());
	}

	/** Some drivers add Channels and callbacks after their start, for example for SunSpec. */
	private void attachGuards() {
		final var wanted = this.guarded();
		for (var address : wanted) {
			if (!(this.channelOf(address) instanceof WriteChannel<?> channel)) {
				continue;
			}
			final var guard = this.guards.get(address);
			if (guard == null || guard.channel != channel) {
				this.guards.put(address, new Guard<>(channel, value -> this.check(address, value)));
			} else {
				guard.takeOver();
			}
		}
		this.guards.entrySet().removeIf(g -> {
			if (wanted.contains(g.getKey())) {
				return false;
			}
			g.getValue().remove();
			return true;
		});
	}

	// ---- setpoints ----

	/** Returns the value that may be written, or null to write nothing. */
	private Object check(Address address, Object value) {
		var result = value;
		for (var limit : this.limits.values()) {
			switch (limit) {
			case Limit.OfTrip trip when trip.values().blocked().contains(address) && this.isTripped(trip) -> {
				return null;
			}
			case Limit.OfSetpoint setpoint when setpoint.values().channel().equals(address) -> {
				final var values = setpoint.values();
				if (!(result instanceof Number number) || values.lower() > values.upper()) {
					this.report(limit, LimitState.BLOCKED);
					return null;
				}
				final var limited = Math.clamp(number.doubleValue(), values.lower(), values.upper());
				if (limited != number.doubleValue()) {
					this.report(limit, LimitState.LIMITED);
					result = (int) limited;
				}
			}
			case Limit.OfSwitch onOff when onOff.values().channel().equals(address) -> {
				if (!this.switchOf(address).allows(value, onOff.values().seconds(), this.clock.getAsLong())) {
					this.report(limit, LimitState.BLOCKED);
					return null;
				}
			}
			default -> {
			}
			}
		}
		return result;
	}

	private Switch switchOf(Address address) {
		return this.switches.computeIfAbsent(address, a -> new Switch(this.clock.getAsLong()));
	}

	private void report(Limit limit, LimitState state) {
		this.states.merge(limit.id(), state, LimitState::worse);
	}

	// ---- control cycle ----

	@Override
	public void handleEvent(Event event) {
		try {
			switch (event.getTopic()) {
			case EdgeEventConstants.TOPIC_CYCLE_BEFORE_CONTROLLERS -> this.beforeControllers();
			case EdgeEventConstants.TOPIC_CYCLE_AFTER_CONTROLLERS -> this.afterControllers();
			}
		} catch (RuntimeException e) {
			this.log.error("The hardware limits cannot be updated: {}", e.toString());
			this.channel(ChannelId.LIMIT_FAILED).setNextValue(true);
		}
	}

	synchronized void beforeControllers() {
		this.showStates();
		this.attachGuards();
		this.guards.values().forEach(Guard::startCycle);
		this.all(Limit.OfSwitch.class).forEach(l -> {
			final var channel = this.channelOf(l.values().channel());
			if (channel != null) {
				this.switchOf(l.values().channel()).read(channel.value().get(), this.clock.getAsLong());
			}
		});
		this.findTrips();
		this.limitBatteries();
		this.findAssetsWithoutLimits();
	}

	/** Shows what the limits did in the last control cycle. */
	private void showStates() {
		final var result = new HashMap<String, LimitState>();
		for (var limit : this.limits.values()) {
			final var state = this.states.getOrDefault(limit.id(), LimitState.NORMAL);
			limit.show(state, this.isTargetMissing(limit));
			limit.assets().forEach(a -> result.merge(a, state, LimitState::worse));
		}
		this.lastStates = Map.copyOf(result);
		this.states.clear();
	}

	private boolean isTargetMissing(Limit limit) {
		return switch (limit) {
		case Limit.OfBattery battery -> !(this.devices.get(battery.values().ess()) instanceof ManagedSymmetricEss);
		case Limit.OfSetpoint setpoint -> !(this.channelOf(setpoint.values().channel()) instanceof WriteChannel<?>);
		case Limit.OfSwitch onOff -> !(this.channelOf(onOff.values().channel()) instanceof WriteChannel<?>);
		case Limit.OfTrip trip -> trip.values().signals().isEmpty()
				|| trip.values().signals().stream().anyMatch(a -> this.channelOf(a) == null)
				|| trip.values().blocked().stream().anyMatch(a -> !(this.channelOf(a) instanceof WriteChannel<?>))
				|| trip.values().esss().stream()
						.anyMatch(e -> !(this.devices.get(e) instanceof ManagedSymmetricEss));
		default -> false;
		};
	}

	private void limitBatteries() {
		final var ranges = new HashMap<String, PowerRange>();
		this.all(Limit.OfBattery.class).forEach(limit -> {
			final var values = limit.values();
			if (this.devices.get(values.ess()) instanceof ManagedSymmetricEss ess) {
				final var range = this.rangeOf(limit, ess);
				ranges.merge(ess.id(), range, LimitCheck::both);
			}
		});
		this.all(Limit.OfTrip.class).filter(this::isTripped).forEach(limit -> {
			this.report(limit, LimitState.TRIPPED);
			limit.values().esss().forEach(id -> ranges.put(id, new PowerRange(0, 0)));
		});

		final var failed = new TreeSet<String>();
		ranges.forEach((id, range) -> {
			if (!(this.devices.get(id) instanceof ManagedSymmetricEss ess)) {
				return;
			}
			try {
				ess.addPowerConstraint("EnerOS hardware limit", ALL, ACTIVE, GREATER_OR_EQUALS, range.min());
				ess.addPowerConstraint("EnerOS hardware limit", ALL, ACTIVE, LESS_OR_EQUALS, range.max());
			} catch (OpenemsException e) {
				failed.add(id);
			}
		});
		if (!failed.equals(this.failed) && !failed.isEmpty()) {
			this.log.error("ALARM: the hardware limits of {} could not be given to the power solver", failed);
		}
		this.failed = failed;
		this.channel(ChannelId.LIMIT_FAILED).setNextValue(!failed.isEmpty());
		this.ranges = Map.copyOf(ranges);
	}

	private static PowerRange both(PowerRange a, PowerRange b) {
		return new PowerRange(Math.max(a.min(), b.min()), Math.min(a.max(), b.max()));
	}

	private PowerRange rangeOf(Limit limit, ManagedSymmetricEss ess) {
		final var values = ((Limit.OfBattery) limit).values();
		final var soc = ess.getSoc().get();
		if (soc == null || this.qualityOf(this.sourceOfSoc(ess)) != Quality.VALID) {
			this.report(limit, LimitState.BLOCKED);
			return new PowerRange(0, 0);
		}
		// OpenEMS can round the power up to the next step of the battery
		final var step = Math.max(1, ess.getPowerPrecision());
		final var min = soc >= values.maxSoc() ? 0 : -(values.maxCharge() / step * step);
		final var max = soc <= values.minSoc() ? 0 : values.maxDischarge() / step * step;
		final var setpoint = ess.getDebugSetActivePower().get();
		if (setpoint != null && (setpoint <= min && min < 0 || setpoint >= max && max > 0)
				|| soc >= values.maxSoc() || soc <= values.minSoc()) {
			this.report(limit, LimitState.LIMITED);
		}
		return new PowerRange(min, max);
	}

	/**
	 * A storage system that consists of a battery and an inverter takes the state of
	 * charge from the battery. Another value that is missing there must not stop it.
	 */
	private Address sourceOfSoc(ManagedSymmetricEss ess) {
		return new Address(setting(ess, "battery.id") instanceof String battery && !battery.isBlank() //
				? battery
				: ess.id(), SOC);
	}

	/** Returns null if the quality is not known. */
	private Quality qualityOf(Address address) {
		final var service = this.quality;
		return service == null ? null
				: service.of(new ChannelAddress(address.component(), address.channel())).orElse(null);
	}

	/**
	 * Writes the limit of a solar inverter that nobody has written in this cycle.
	 * Without it, several drivers of OpenEMS set the inverter to its full power.
	 */
	void afterControllers() {
		this.all(Limit.OfSetpoint.class).forEach(limit -> {
			final var values = limit.values();
			final var guard = this.guards.get(values.channel());
			if (guard == null || guard.isWritten() || !values.channel().channel().equals(POWER_LIMIT)
					|| !(this.devices.get(values.channel().component()) instanceof ManagedSymmetricPvInverter)) {
				return;
			}
			try {
				guard.channel.setNextWriteValueFromObject(values.upper());
			} catch (OpenemsNamedException e) {
				this.log.warn("The limit of {} cannot be written: {}", values.channel(), e.getMessage());
			}
		});
	}

	private void findAssetsWithoutLimits() {
		final var batteries = new TreeSet<String>();
		this.all(Limit.OfBattery.class).forEach(l -> batteries.add(l.values().ess()));
		final var inverters = new TreeSet<String>();
		this.all(Limit.OfSetpoint.class).filter(l -> l.values().channel().channel().equals(POWER_LIMIT))
				.forEach(l -> inverters.add(l.values().channel().component()));
		final var result = new TreeSet<String>();
		for (var device : this.devices.values()) {
			if (isReadOnly(device)) {
				continue;
			}
			if (device instanceof ManagedSymmetricEss ess && ess.isManaged() && !(device instanceof MetaEss)
					&& !batteries.contains(device.id())) {
				result.add(device.id());
			}
			if (device instanceof ManagedSymmetricPvInverter && !isCluster(device)
					&& !inverters.contains(device.id())) {
				result.add(device.id());
			}
		}
		if (!result.equals(this.withoutLimits) && !result.isEmpty()) {
			this.log.warn("These assets can be controlled and have no hardware limits: {}", result);
		}
		this.withoutLimits = result;
		this.channel(ChannelId.ASSET_WITHOUT_LIMITS).setNextValue(!result.isEmpty());
	}

	private static Object setting(OpenemsComponent device, String name) {
		final var context = device.getComponentContext();
		return context == null ? null : context.getProperties().get(name);
	}

	private static boolean isReadOnly(OpenemsComponent device) {
		return Boolean.TRUE.equals(setting(device, "readOnly")) || Boolean.TRUE.equals(setting(device, "readOnlyMode"));
	}

	private static boolean isCluster(OpenemsComponent device) {
		return setting(device, "pvInverter.ids") != null;
	}

	// ---- trips ----

	private boolean isTripped(Limit limit) {
		return this.trips.containsKey(limit.id());
	}

	private void holdIfUnknown(Limit.OfTrip limit) {
		this.trips.putIfAbsent(limit.id(), new TripStore.Trip(now(), "the stored trips could not be read"));
	}

	private static String now() {
		return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
	}

	private void findTrips() {
		this.all(Limit.OfTrip.class).filter(l -> !this.isTripped(l)).forEach(limit -> {
			final var seen = limit.values().signals().stream()
					.filter(a -> this.channelOf(a) != null && isOn(this.channelOf(a).value().get()))
					.map(Address::toString).sorted().toList();
			if (!seen.isEmpty()) {
				this.trips.put(limit.id(), new TripStore.Trip(now(), String.join(", ", seen)));
				this.log.error("ALARM: {} has tripped: {}. It is stopped until it is released", limit.id(), seen);
				this.storeTrips();
			}
		});
		this.channel(ChannelId.TRIPPED_ASSETS).setNextValue(this.trips.size());
	}

	private static boolean isOn(Object value) {
		return Boolean.TRUE.equals(value) || value instanceof Number n && n.doubleValue() != 0;
	}

	private boolean storeTrips() {
		try {
			this.store.write(new TreeMap<>(this.trips));
			this.isEveryTripHeld = false;
			this.channel(ChannelId.TRIPS_NOT_STORED).setNextValue(false);
			return true;
		} catch (IOException e) {
			this.log.error("ALARM: the trips cannot be stored: {}", e.toString());
			this.channel(ChannelId.TRIPS_NOT_STORED).setNextValue(true);
			return false;
		}
	}

	/**
	 * Releases an asset after a trip.
	 *
	 * @param user   who releases it
	 * @param id     the ID of the trip limit
	 * @param reason why it is safe now
	 * @throws OpenemsException if the trip is still there or cannot be checked
	 */
	synchronized void release(String user, String id, String reason) throws OpenemsException {
		if (reason.isBlank() || reason.length() > MAX_REASON) {
			throw new OpenemsException("A reason of at most " + MAX_REASON + " characters is needed");
		}
		if (!(this.limits.get(id) instanceof Limit.OfTrip limit) || !this.isTripped(limit)) {
			throw new OpenemsException("No trip of " + id + " waits for a release");
		}
		for (var signal : limit.values().signals()) {
			final var channel = this.channelOf(signal);
			if (channel == null || channel.value().get() == null || this.qualityOf(signal) != Quality.VALID) {
				throw new OpenemsException("Not released: " + signal + " cannot be read");
			}
			if (isOn(channel.value().get())) {
				throw new OpenemsException("Not released: " + signal + " still shows the trip. Reset the device first");
			}
		}
		final var trip = this.trips.remove(id);
		if (!this.storeTrips()) {
			this.trips.put(id, trip);
			throw new OpenemsException("Not released: the release cannot be stored");
		}
		this.log.warn("{} released {}, tripped since {}. Reason: {}", oneLine(user), id, trip.since(), oneLine(reason));
	}

	private static String oneLine(String text) {
		return text.replaceAll("\\p{Cntrl}", " ");
	}

	@Override
	public void buildJsonApiRoutes(JsonApiBuilder builder) {
		builder.handleRequest(RELEASE, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.ADMIN)), //
				call -> {
					final var user = call.get(EdgeKeys.USER_KEY);
					final var params = call.getRequest().getParams();
					this.release(user.getId() + ": " + user.getName(), JsonUtils.getAsString(params, "limit"),
							JsonUtils.getAsString(params, "reason"));
					return new GenericJsonrpcResponseSuccess(call.getRequest().getId(), new JsonObject());
				});
	}

	// ---- for other modules ----

	@Override
	public Optional<PowerRange> powerOf(String essId) {
		return Optional.ofNullable(this.ranges.get(essId));
	}

	@Override
	public Optional<LimitState> stateOf(String componentId) {
		return Optional.ofNullable(this.lastStates.get(componentId));
	}

	@Override
	public String debugLog() {
		return this.trips.isEmpty() ? null : "Tripped:" + String.join(",", new TreeSet<>(this.trips.keySet()));
	}
}
