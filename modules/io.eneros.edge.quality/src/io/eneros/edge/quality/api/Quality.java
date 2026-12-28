package io.eneros.edge.quality.api;

/**
 * Whether the value of a Channel can be used. See the Data and Telemetry
 * Specification, section 10. The order is the one for site totals: the last of
 * the states of its sources counts.
 */
public enum Quality {
	/** The value was read and is not older than its threshold. */
	VALID,
	/** The asset does not offer the Channel, or it is not configured. */
	UNAVAILABLE,
	/** The last usable value is older than its threshold. */
	STALE,
	/** The device answers, but the value cannot be used. */
	INVALID,
	/** No usable value arrives from the device. */
	COMMUNICATION_FAILED;

	/**
	 * Gets the worse of two states.
	 *
	 * @param other the other state
	 * @return the worse one
	 */
	public Quality worse(Quality other) {
		return this.compareTo(other) >= 0 ? this : other;
	}
}
