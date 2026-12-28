package io.eneros.backend.configdelivery;

import com.google.gson.JsonObject;

import io.openems.common.session.Role;

/** The connection to one Edge. */
interface EdgeLink {

	/** Returns an object that stays the same as long as Edge stays connected, or null if it is offline. */
	Object connection();

	/**
	 * Sends a request to the configuration store of Edge and waits for the answer.
	 *
	 * @param userId   the User-ID
	 * @param userName the name of the user
	 * @param role     the OpenEMS role of the user
	 * @param method   the method
	 * @param params   the parameters
	 * @return the answer
	 * @throws InterruptedException if Backend stops
	 * @throws Exception            if there is no answer, or an error
	 */
	JsonObject ask(String userId, String userName, Role role, String method, JsonObject params) throws Exception;
}
