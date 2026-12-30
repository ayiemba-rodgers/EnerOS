package io.eneros.edge.control.api;

import io.openems.edge.meter.api.ElectricityMeter;

/**
 * The connection of the site to the utility grid. Controllers read the grid power
 * from this meter, and never from the site total of OpenEMS, which includes
 * generators.
 */
public interface UtilityGrid {

	/**
	 * What is known about the utility grid in this control cycle.
	 *
	 * @param meter  the utility grid meter with a valid power, or null if the grid
	 *               power cannot be used
	 * @param reason why it cannot be used, for the user. Empty if it can
	 */
	record State(ElectricityMeter meter, String reason) {

		/**
		 * Tells whether the grid power can be used.
		 *
		 * @return true if so
		 */
		public boolean isUsable() {
			return this.meter != null;
		}
	}

	/**
	 * Gets the state in this control cycle.
	 *
	 * @return the state
	 */
	State state();
}
