package io.eneros.edge.clock;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventConstants;
import org.osgi.service.event.EventHandler;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.edge.clock.api.ClockState;
import io.eneros.edge.clock.api.ClockStatus;
import io.eneros.edge.clock.api.EdgeClock;
import io.openems.common.channel.Level;
import io.openems.common.channel.Unit;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.event.EdgeEventConstants;

/**
 * Tells whether the system clock can be trusted. The clock itself is kept right
 * by the time service of the gateway. See the Detailed Design Document, section
 * 9.4.
 */
@Designate(ocd = Config.class)
@Component(name = "EnerOS.Clock", immediate = true, property = { "enabled=true",
		EventConstants.EVENT_TOPIC + "=" + EdgeEventConstants.TOPIC_CYCLE_BEFORE_PROCESS_IMAGE })
public class ClockCheck extends AbstractOpenemsComponent implements OpenemsComponent, EdgeClock, EventHandler {

	static final String ID = "_enerosClock";
	static final int DEFAULT_MAX_ERROR_MILLIS = 1000;
	static final int DEFAULT_PORT = 123;

	private static final int HIGHEST_MAX_ERROR_MILLIS = 10_000;
	private static final long ASK_EVERY_MILLIS = 5_000;
	/** An older answer says nothing about the clock any more. */
	private static final long ANSWER_VALID_NANOS = TimeUnit.SECONDS.toNanos(20);
	/** A change of the clock that is written to the log. */
	private static final long JUMP_MILLIS = 1000;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		SYNCHRONIZED(Doc.of(OpenemsType.BOOLEAN) //
				.text("The clock is synchronized, and its estimated error is within the limit")),
		ESTIMATED_ERROR(Doc.of(OpenemsType.LONG) //
				.unit(Unit.MILLISECONDS) //
				.text("The largest error of the clock that the time service expects")),
		LAST_SYNCHRONIZATION(Doc.of(OpenemsType.LONG) //
				.unit(Unit.UNIX_TIMESTAMP_SECONDS) //
				.text("The last synchronization, in UTC")),
		NOT_SYNCHRONIZED(Doc.of(Level.WARNING) //
				.text("The clock is not synchronized, so its time cannot be trusted")),
		STATE_UNKNOWN(Doc.of(Level.WARNING) //
				.text("The time service of the gateway does not answer, so the clock counts as not synchronized")),
		SETTINGS_NOT_VALID(Doc.of(Level.WARNING) //
				.text("A setting of the clock check is not valid. Its default is used"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	/**
	 * An answer of the time service.
	 *
	 * @param answer the answer
	 * @param nanos  when it arrived, on the clock that is never corrected
	 * @param lead   the system clock minus that clock, in milliseconds
	 */
	private record Reading(NtpAnswer answer, long nanos, long lead) {
	}

	private final Logger log = LoggerFactory.getLogger(ClockCheck.class);
	private final LongSupplier nanoTime;
	private final LongSupplier systemMillis;

	private volatile Duration maxError = Duration.ofMillis(DEFAULT_MAX_ERROR_MILLIS);
	private volatile Reading reading;
	/** The one in use. A thread that asks an older one ends. */
	private volatile TimeService service;
	private Thread thread;
	private ClockState logged;
	private Long lastLead;

	public ClockCheck() {
		this(System::nanoTime, System::currentTimeMillis);
	}

	ClockCheck(LongSupplier nanoTime, LongSupplier systemMillis) {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
		this.nanoTime = nanoTime;
		this.systemMillis = systemMillis;
	}

	@Activate
	private void activate(ComponentContext context, Config config) {
		super.activate(context, ID, "EnerOS Clock", true);
		this.start(config);
		this.log.info("The clock is checked with the time service of the gateway");
	}

	@Modified
	private void modified(ComponentContext context, Config config) {
		super.modified(context, ID, "EnerOS Clock", true);
		this.stop();
		this.start(config);
	}

	@Override
	@Deactivate
	protected void deactivate() {
		this.stop();
		super.deactivate();
	}

	private void start(Config config) {
		final var service = TimeService.onPort(this.use(config.maxErrorMillis(), config.port()));
		this.service = service;
		this.thread = Thread.ofPlatform().daemon().name(ID).start(() -> {
			while (this.service == service) {
				this.ask(service);
				try {
					Thread.sleep(ASK_EVERY_MILLIS);
				} catch (InterruptedException e) {
					return;
				}
			}
		});
	}

	private void stop() {
		this.service = null;
		this.thread.interrupt();
		this.reading = null;
	}

	/**
	 * Takes over the settings. The default replaces a value that is not valid.
	 *
	 * @param maxErrorMillis the largest error
	 * @param port           the port of the time service
	 * @return the port to use
	 */
	int use(int maxErrorMillis, int port) {
		final var isErrorValid = maxErrorMillis >= 1 && maxErrorMillis <= HIGHEST_MAX_ERROR_MILLIS;
		final var isPortValid = port >= 1 && port <= 65535;
		if (!isErrorValid) {
			this.log.warn("maxErrorMillis={} is not valid, so {} is used", maxErrorMillis, DEFAULT_MAX_ERROR_MILLIS);
		}
		if (!isPortValid) {
			this.log.warn("port={} is not valid, so {} is used", port, DEFAULT_PORT);
		}
		this.maxError = Duration.ofMillis(isErrorValid ? maxErrorMillis : DEFAULT_MAX_ERROR_MILLIS);
		this.channel(ChannelId.SETTINGS_NOT_VALID).setNextValue(!isErrorValid || !isPortValid);
		return isPortValid ? port : DEFAULT_PORT;
	}

	/** Asks the time service. Without an answer, the last one stays until it is too old. */
	void ask(TimeService service) {
		try {
			final var before = this.lead();
			final var answer = service.ask();
			this.reading = new Reading(answer, this.nanoTime.getAsLong(), before);
		} catch (IOException | RuntimeException e) {
			this.log.debug("The time service does not answer: {}", e.toString());
		}
	}

	private long lead() {
		return this.systemMillis.getAsLong() - TimeUnit.NANOSECONDS.toMillis(this.nanoTime.getAsLong());
	}

	@Override
	public ClockStatus status() {
		final var reading = this.reading;
		if (reading == null || this.nanoTime.getAsLong() - reading.nanos > ANSWER_VALID_NANOS) {
			return new ClockStatus(ClockState.UNKNOWN, Optional.empty(), Optional.empty());
		}
		final var answer = reading.answer;
		if (!answer.isSynchronized()) {
			return new ClockStatus(ClockState.NOT_SYNCHRONIZED, Optional.empty(), Optional.empty());
		}
		// If the clock was changed after the answer, the answer is about another time
		final var changed = Duration.ofMillis(Math.abs(this.lead() - reading.lead));
		final var isChanged = changed.compareTo(this.maxError) > 0;
		final var error = isChanged ? answer.error().plus(changed) : answer.error();
		return new ClockStatus(//
				error.compareTo(this.maxError) > 0 ? ClockState.NOT_SYNCHRONIZED : ClockState.SYNCHRONIZED, //
				Optional.of(error), answer.lastSync());
	}

	// ---- control cycle ----

	@Override
	public void handleEvent(Event event) {
		this.update();
	}

	/** Shows the status, and writes a change of it to the log. */
	void update() {
		final var lead = this.lead();
		if (this.lastLead != null && Math.abs(lead - this.lastLead) >= JUMP_MILLIS) {
			this.log.warn("The clock was set {} by {} ms", lead > this.lastLead ? "forward" : "back",
					Math.abs(lead - this.lastLead));
		}
		this.lastLead = lead;

		final var status = this.status();
		final var state = status.state();
		if (state != this.logged) {
			switch (state) {
			case SYNCHRONIZED -> this.log.info("The clock is synchronized");
			case NOT_SYNCHRONIZED -> this.log.warn("The clock is not synchronized{}", status.estimatedError() //
					.map(e -> ". Its error can be " + e.toMillis() + " ms, and " + this.maxError.toMillis() + " ms is allowed")
					.orElse(""));
			case UNKNOWN -> this.log.warn("The state of the clock is not known, because the time service does not answer");
			}
			this.logged = state;
		}
		this.channel(ChannelId.SYNCHRONIZED).setNextValue(status.isSynchronized());
		this.channel(ChannelId.ESTIMATED_ERROR).setNextValue(status.estimatedError().map(Duration::toMillis).orElse(null));
		this.channel(ChannelId.LAST_SYNCHRONIZATION)
				.setNextValue(status.lastSync().map(i -> i.getEpochSecond()).orElse(null));
		this.channel(ChannelId.NOT_SYNCHRONIZED).setNextValue(state == ClockState.NOT_SYNCHRONIZED);
		this.channel(ChannelId.STATE_UNKNOWN).setNextValue(state == ClockState.UNKNOWN);
	}

	@Override
	public String debugLog() {
		final var state = this.status().state();
		return state == ClockState.SYNCHRONIZED ? null : "Clock:" + state;
	}
}
