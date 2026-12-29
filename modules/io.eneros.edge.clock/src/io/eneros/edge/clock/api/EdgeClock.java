package io.eneros.edge.clock.api;

/**
 * Tells other EnerOS modules on Edge whether the system clock can be trusted. If
 * this service is missing, the clock must be treated as not synchronized.
 */
public interface EdgeClock {

	/**
	 * Gets the status of the clock at this moment. It never waits.
	 *
	 * @return the status
	 */
	ClockStatus status();
}
