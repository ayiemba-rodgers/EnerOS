package io.openems.edge.common.jsonapi;

/**
 * Runs a change as OpenEMS runs a request. The store recognizes a request by the
 * package of its caller.
 */
public final class TestRequest {

	public interface Change {
		void run() throws Exception;
	}

	private TestRequest() {
	}

	/**
	 * Runs a change.
	 *
	 * @param change the change
	 * @throws Exception on error
	 */
	public static void run(Change change) throws Exception {
		change.run();
	}
}
