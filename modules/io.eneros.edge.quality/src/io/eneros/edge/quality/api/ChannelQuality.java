package io.eneros.edge.quality.api;

import java.util.Optional;

import io.openems.common.types.ChannelAddress;

/** Tells other EnerOS modules on Edge whether the value of a Channel can be used. */
public interface ChannelQuality {

	/**
	 * Gets the quality of a Channel at this moment.
	 *
	 * @param channel the address of the Channel
	 * @return the quality, or empty if it is not known. An empty result must never
	 *         be treated as {@link Quality#VALID}
	 */
	Optional<Quality> of(ChannelAddress channel);

	/**
	 * Gets the communication state of a device.
	 *
	 * @param componentId the ID of the Component
	 * @return whether usable values arrive from the device, or empty if the
	 *         Component does not read a device itself
	 */
	Optional<Boolean> isReachable(String componentId);
}
