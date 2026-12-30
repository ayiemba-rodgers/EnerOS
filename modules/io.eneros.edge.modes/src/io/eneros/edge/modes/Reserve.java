package io.eneros.edge.modes;

/**
 * Keeps a battery from being discharged below its reserve. Without a distance, the
 * battery would switch on and off while its state of charge moves around the
 * reserve.
 */
final class Reserve {

	private boolean isReached;

	/**
	 * Takes the state of charge.
	 *
	 * @param soc      the state of charge in %
	 * @param reserve  the reserve in %
	 * @param distance how far above the reserve the battery may be discharged again
	 * @return true if the battery must not be discharged
	 */
	boolean isReached(int soc, int reserve, int distance) {
		if (soc <= reserve) {
			this.isReached = true;
		} else if (soc >= Math.min(100, reserve + distance)) {
			this.isReached = false;
		}
		return this.isReached;
	}
}
