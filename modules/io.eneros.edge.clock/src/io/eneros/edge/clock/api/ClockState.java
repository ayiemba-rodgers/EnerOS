package io.eneros.edge.clock.api;

/** Whether the system clock of the Edge can be trusted. */
public enum ClockState {
	/** The estimated error of the clock is within the limit. */
	SYNCHRONIZED,
	/** The clock was never synchronized, or its estimated error is over the limit. */
	NOT_SYNCHRONIZED,
	/** The time service does not answer, so nothing is known about the clock. */
	UNKNOWN;
}
