package io.eneros.edge.control.api;

import io.openems.edge.meter.api.ElectricityMeter;

/**
 * The connection of the site to the utility grid. Controllers read the grid power
 * from this meter, and never from the site total of OpenEMS, which includes
 * generators.
 */
public interface UtilityGrid {

	/** What is known about the utility grid. */
	enum Condition {
		/** The meter sends a valid power. */
		USABLE,
		/** The site has no grid connection, or the grid has no voltage. */
		ABSENT,
		/** The settings or the values do not tell. The grid can be there. */
		UNKNOWN
	}

	/**
	 * What is known about the utility grid in this control cycle.
	 *
	 * @param condition what is known
	 * @param meter     the utility grid meter with a valid power, or null if the grid
	 *                  power cannot be used
	 * @param reason    why it cannot be used, for the user. Empty if it can
	 */
	record State(Condition condition, ElectricityMeter meter, String reason) {

		/**
		 * The grid power can be used.
		 *
		 * @param meter the utility grid meter
		 * @return the state
		 */
		public static State usable(ElectricityMeter meter) {
			return new State(Condition.USABLE, meter, "");
		}

		/**
		 * There is no utility grid now.
		 *
		 * @param reason why
		 * @return the state
		 */
		public static State absent(String reason) {
			return new State(Condition.ABSENT, null, reason);
		}

		/**
		 * It is not known whether there is a utility grid, or what its power is.
		 *
		 * @param reason why
		 * @return the state
		 */
		public static State unknown(String reason) {
			return new State(Condition.UNKNOWN, null, reason);
		}

		/**
		 * Tells whether the grid power can be used.
		 *
		 * @return true if so
		 */
		public boolean isUsable() {
			return this.condition == Condition.USABLE;
		}
	}

	/**
	 * Gets the state in this control cycle.
	 *
	 * @return the state
	 */
	State state();
}
