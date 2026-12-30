package io.eneros.edge.modes;

/** Tells whether there is an outage. A short interruption does not count. */
final class Outage {

	/** What is seen in a control cycle. */
	enum Sign {
		LOST, BACK,
		/** The meter does not tell. What was known stays. */
		UNKNOWN
	}

	private Boolean isActive;
	private Sign last = Sign.UNKNOWN;
	private long since;

	/**
	 * Takes what is seen.
	 *
	 * @param sign        what is seen
	 * @param now         the time in seconds
	 * @param outageDelay how long the grid must be lost, in seconds
	 * @param returnDelay how long it must be back, in seconds
	 * @return true during an outage, or null if it is not known yet
	 */
	Boolean update(Sign sign, long now, int outageDelay, int returnDelay) {
		if (sign != this.last) {
			this.last = sign;
			this.since = now;
		}
		if (sign == Sign.LOST && now - this.since >= outageDelay) {
			this.isActive = true;
		} else if (sign == Sign.BACK && now - this.since >= (this.isActive == null ? outageDelay : returnDelay)) {
			// After a start of Edge, the generator meter can need some seconds to answer
			this.isActive = false;
		}
		return this.isActive;
	}

	void reset() {
		this.isActive = null;
		this.last = Sign.UNKNOWN;
	}
}
