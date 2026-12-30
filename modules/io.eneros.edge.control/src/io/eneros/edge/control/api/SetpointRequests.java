package io.eneros.edge.control.api;

import java.util.List;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/**
 * Takes the requests of the EnerOS Controllers while the Scheduler runs them. For
 * each asset, the first request in the order counts.
 */
public interface SetpointRequests {

	/**
	 * Submits the requests of a Controller for this control cycle.
	 *
	 * @param requester the Controller
	 * @param requests  its requests
	 * @throws OpenemsNamedException if an asset does not exist or cannot be controlled
	 */
	void submit(Requester requester, List<Request> requests) throws OpenemsNamedException;
}
