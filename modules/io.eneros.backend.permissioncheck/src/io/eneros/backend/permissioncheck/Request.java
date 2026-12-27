package io.eneros.backend.permissioncheck;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.jsonrpc.base.JsonrpcRequest;
import io.openems.common.jsonrpc.request.ComponentJsonApiRequest;

/**
 * What a request to a site asks for.
 *
 * @param componentId the Component that receives it, or null for the site itself
 * @param method      the method
 */
record Request(String componentId, String method) {

	private static final int MAX_LENGTH = 100;

	/**
	 * Reads a request with the parser that OpenEMS uses, so that both see the same.
	 *
	 * @param payload the request inside the request to the site
	 * @return the {@link Request}
	 * @throws OpenemsNamedException if it cannot be read
	 */
	static Request from(JsonrpcRequest payload) throws OpenemsNamedException {
		if (!ComponentJsonApiRequest.METHOD.equals(payload.getMethod())) {
			return new Request(null, payload.getMethod());
		}
		final var request = ComponentJsonApiRequest.from(payload);
		return new Request(request.getComponentId(), request.getPayload().getMethod());
	}

	/**
	 * Makes text from a user safe for the log.
	 *
	 * @param text the text
	 * @return the text without special characters, and not too long
	 */
	static String clean(String text) {
		final var start = text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) : text;
		return start.replaceAll("[^A-Za-z0-9_./@:-]", "?");
	}

	@Override
	public String toString() {
		return clean(this.componentId == null ? this.method : this.componentId + "/" + this.method);
	}
}
