package io.eneros.edge.log;

import java.util.Optional;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.function.ThrowingConsumer;

/**
 * Follows the values that are written to one Channel. A number can change in every
 * control cycle, so it gets at most one entry a minute, with its lowest and highest
 * value since the last one. Other values get an entry when they change.
 */
final class Setpoint implements ThrowingConsumer<Object, OpenemsNamedException> {

	private static final long MINUTE_NANOS = 60_000_000_000L;
	/** OpenEMS writes a power setpoint again in every control cycle. */
	private static final int CYCLES_UNTIL_ENDED = 5;

	final String address;
	/** The latest value since the last control cycle. Set by the thread that writes. */
	private volatile Object next;

	private Object written;
	private Object logged;
	private long loggedAt;
	private double min;
	private double max;
	private int cyclesWithout;

	Setpoint(String address) {
		this.address = address;
	}

	/** Is called by the Channel for each value, also for an empty one. */
	@Override
	public void accept(Object value) {
		if (value != null) {
			this.next = value;
		}
	}

	/**
	 * Is called once in each control cycle.
	 *
	 * @param now the time in nanoseconds
	 * @return the text of an entry, or empty
	 */
	Optional<String> update(long now) {
		final var value = this.next;
		this.next = null;
		if (value == null) {
			return this.logged instanceof Number && ++this.cyclesWithout == CYCLES_UNTIL_ENDED ? this.end()
					: Optional.empty();
		}
		this.cyclesWithout = 0;
		this.written = value;
		if (!(value instanceof Number number)) {
			if (value.equals(this.logged)) {
				return Optional.empty();
			}
			final var before = this.logged == null ? "" : " (before: " + this.logged + ")";
			this.logged = value;
			return Optional.of(this.address + " is set to " + value + before);
		}
		final var isFirst = this.logged == null;
		this.min = isFirst ? number.doubleValue() : Math.min(this.min, number.doubleValue());
		this.max = isFirst ? number.doubleValue() : Math.max(this.max, number.doubleValue());
		final var isChanged = !value.equals(this.logged) || this.min != this.max;
		if (!isFirst && (!isChanged || now - this.loggedAt < MINUTE_NANOS)) {
			return Optional.empty();
		}
		final var range = this.min == this.max ? "" : ". Since the last entry: " + text(this.min) + " to " + text(this.max);
		this.logged = value;
		this.loggedAt = now;
		this.min = this.max = number.doubleValue();
		return Optional.of(this.address + " is set to " + value + range);
	}

	private Optional<String> end() {
		final var range = this.min == this.max ? "" : ". Since the last entry: " + text(this.min) + " to " + text(this.max);
		this.logged = null;
		this.cyclesWithout = 0;
		return Optional.of(this.address + " is not written any more. Last value: " + this.written + range);
	}

	private static String text(double value) {
		return value == Math.rint(value) && Math.abs(value) < 1e15 ? String.valueOf((long) value) : String.valueOf(value);
	}
}
