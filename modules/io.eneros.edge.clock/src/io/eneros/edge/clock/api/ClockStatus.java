package io.eneros.edge.clock.api;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * What is known about the system clock at one moment.
 *
 * @param state          whether the clock can be trusted
 * @param estimatedError the largest error that the time service expects, or
 *                       empty if it is not known
 * @param lastSync       the last synchronization, or empty if there was none or
 *                       it is not known
 */
public record ClockStatus(ClockState state, Optional<Duration> estimatedError, Optional<Instant> lastSync) {

	/**
	 * Whether a time can be compared with the clock, for example the expiry of a
	 * command. An unknown state counts as not synchronized.
	 *
	 * @return true only if the clock is synchronized
	 */
	public boolean isSynchronized() {
		return this.state == ClockState.SYNCHRONIZED;
	}
}
