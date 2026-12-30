package io.eneros.edge.control.api;

/** A Controller that gives its requests to {@link SetpointRequests}. */
public interface Requester {

	/**
	 * Gets the Component-ID.
	 *
	 * @return the ID
	 */
	String id();

	/**
	 * Takes the outcome at the end of each control cycle, also without a request.
	 *
	 * @param outcome the outcome
	 */
	void show(Outcome outcome);
}
