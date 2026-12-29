package io.eneros.edge.limits;

import java.util.Set;

import io.eneros.edge.limits.api.LimitState;

/** One configured limit. Its settings can change while it is in use. */
interface Limit {

	String id();

	/** The Component-IDs of the assets that it limits. */
	Set<String> assets();

	void show(LimitState state, boolean isTargetMissing);

	/** Keeps the power and the state of charge of a battery. */
	interface OfBattery extends Limit {

		record Values(String ess, int maxCharge, int maxDischarge, int minSoc, int maxSoc) {
		}

		Values values();

		@Override
		default Set<String> assets() {
			return Set.of(this.values().ess());
		}
	}

	/** Keeps the values of one Channel in a range. */
	interface OfSetpoint extends Limit {

		record Values(Address channel, int lower, int upper) {
		}

		Values values();

		@Override
		default Set<String> assets() {
			return Set.of(this.values().channel().component());
		}
	}

	/** Keeps a minimum time between two changes of an on/off Channel. */
	interface OfSwitch extends Limit {

		record Values(Address channel, int seconds) {
		}

		Values values();

		@Override
		default Set<String> assets() {
			return Set.of(this.values().channel().component());
		}
	}

	/** Stops an asset after a trip until it is released. */
	interface OfTrip extends Limit {

		/**
		 * The settings.
		 *
		 * @param signals the Channels that are true during a trip
		 * @param blocked the Channels that may not be written after a trip, such as start and reset
		 * @param esss    the batteries that are held at 0 W
		 */
		record Values(Set<Address> signals, Set<Address> blocked, Set<String> esss) {
		}

		Values values();

		@Override
		default Set<String> assets() {
			final var result = new java.util.TreeSet<>(this.values().esss());
			this.values().signals().forEach(a -> result.add(a.component()));
			this.values().blocked().forEach(a -> result.add(a.component()));
			return result;
		}
	}
}
