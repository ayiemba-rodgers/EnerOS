package io.eneros.edge.control.api;

import java.util.List;

/**
 * The result of a Controller in one control cycle.
 *
 * @param requests its requests, at most one for each asset. Empty if it needs nothing
 * @param reason   why, for the user
 */
public record Decision(List<Request> requests, String reason) {

	public Decision {
		requests = List.copyOf(requests);
	}

	/**
	 * Requests nothing.
	 *
	 * @param reason why
	 * @return the decision
	 */
	public static Decision none(String reason) {
		return new Decision(List.of(), reason);
	}

	/**
	 * Requests something for one asset.
	 *
	 * @param request the request
	 * @param reason  why
	 * @return the decision
	 */
	public static Decision of(Request request, String reason) {
		return new Decision(List.of(request), reason);
	}
}
