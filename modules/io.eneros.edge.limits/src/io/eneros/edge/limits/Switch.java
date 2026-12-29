package io.eneros.edge.limits;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Remembers when an on/off Channel changed last. */
final class Switch {

	private Object read;
	/** What the device has, or will have once it follows the last command. */
	private Object expected;
	private long changedAt;

	/**
	 * After a start, nobody knows when the last change was.
	 *
	 * @param now the time in nanoseconds
	 */
	Switch(long now) {
		this.changedAt = now;
	}

	/** Follows a change on the device, for example by hand. */
	synchronized void read(Object value, long now) {
		if (value == null || value.equals(this.read)) {
			return;
		}
		if (this.read != null && !value.equals(this.expected)) {
			this.changedAt = now;
		}
		this.read = value;
		this.expected = value;
	}

	/** Returns true if the value may be written now. */
	synchronized boolean allows(Object value, int seconds, long now) {
		if (this.expected == null) {
			return false; // the state of the device is not known yet
		}
		if (Objects.equals(value, this.expected)) {
			return true;
		}
		if (now - this.changedAt < TimeUnit.SECONDS.toNanos(seconds)) {
			return false;
		}
		this.expected = value;
		this.changedAt = now;
		return true;
	}
}
