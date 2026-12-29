package io.eneros.edge.limits.api;

import java.util.Optional;

/** Tells other EnerOS modules on Edge the hardware limits of the assets. */
public interface HardwareLimits {

	/**
	 * The power that a battery may be given now.
	 *
	 * @param min the highest charge power in W, zero or negative
	 * @param max the highest discharge power in W, zero or positive
	 */
	record PowerRange(int min, int max) {
	}

	/**
	 * Gets the power range of a battery in this control cycle. It is zero after a trip,
	 * or while the state of charge is not valid.
	 *
	 * @param essId the Component-ID of the battery
	 * @return the range, or empty if the battery has no limits
	 */
	Optional<PowerRange> powerOf(String essId);

	/**
	 * Gets what the limits do with an asset.
	 *
	 * @param componentId the Component-ID of the asset
	 * @return the state in the last control cycle, or empty if the asset has no limits
	 */
	Optional<LimitState> stateOf(String componentId);
}
