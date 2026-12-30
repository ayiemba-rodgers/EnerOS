package io.eneros.edge.control.api;

/**
 * What a Controller requests for one asset in one control cycle. The power of a
 * battery is in W: positive discharges, negative charges.
 */
public sealed interface Request {

	/**
	 * Gets what is controlled.
	 *
	 * @return the Component-ID of a battery, or the address of any other Channel
	 */
	String target();

	/**
	 * One power for a battery.
	 *
	 * @param target       the Component-ID of the battery
	 * @param watt         the power
	 * @param isClosedLoop true if the power was calculated from a measured value that it
	 *                     changes, such as the grid power. OpenEMS then filters it, so
	 *                     that it does not oscillate
	 */
	record Power(String target, int watt, boolean isClosedLoop) implements Request {
		@Override
		public String toString() {
			return this.target + "=" + this.watt;
		}
	}

	/**
	 * Limits for the power of a battery. They leave room for the Controllers below.
	 *
	 * @param target the Component-ID of the battery
	 * @param lower  the lowest power, or {@link #NO_LOWER}
	 * @param upper  the highest power, or {@link #NO_UPPER}
	 */
	record PowerRange(String target, int lower, int upper) implements Request {

		/** Charging is not limited. */
		public static final int NO_LOWER = Integer.MIN_VALUE;
		/** Discharging is not limited. */
		public static final int NO_UPPER = Integer.MAX_VALUE;

		public PowerRange {
			if (lower > upper) {
				throw new IllegalArgumentException("The lower limit " + lower + " is above the upper limit " + upper);
			}
		}

		@Override
		public String toString() {
			return this.target + "=" + (this.lower == NO_LOWER ? "any" : this.lower) + ".."
					+ (this.upper == NO_UPPER ? "any" : this.upper);
		}
	}

	/**
	 * A value for a Channel that is written directly, such as a relay or the power
	 * limit of a solar inverter.
	 *
	 * @param target the address of the Channel, for example io0/Relay1
	 * @param value  the value
	 */
	record ChannelValue(String target, Object value) implements Request {
		public ChannelValue {
			java.util.Objects.requireNonNull(value);
		}

		@Override
		public String toString() {
			return this.target + "=" + this.value;
		}
	}
}
