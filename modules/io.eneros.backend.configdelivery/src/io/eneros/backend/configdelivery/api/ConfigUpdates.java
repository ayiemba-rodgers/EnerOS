package io.eneros.backend.configdelivery.api;

import org.osgi.annotation.versioning.ProviderType;

import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/**
 * Configuration updates for the sites. See the Detailed Design Document, section
 * 11.4, and the API and Interface Specification, section 7.5.
 *
 * <p>
 * This service does not check whether the user may do this. The caller shall do
 * that first. The role of the author is checked again before an update is sent.
 */
@ProviderType
public interface ConfigUpdates {

	/**
	 * Takes an update. It is sent as soon as the site is online and all earlier
	 * updates have ended.
	 *
	 * @param userId   the User-ID of the author
	 * @param userName the name of the author
	 * @param edgeId   the Edge-ID of the site
	 * @param params   {@code basedOn} and {@code operations}
	 * @return the {@code updateId} and {@code state}, or the state {@code INVALID}
	 *         with the {@code reason}
	 * @throws OpenemsNamedException if it cannot be stored or recorded
	 */
	public JsonObject submit(String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException;

	/**
	 * Restores a snapshot, loads a template, enters secrets afterwards, or releases
	 * the Controllers. These are updates too, but only for a site that is online: they
	 * never wait for the site, and are never sent twice.
	 *
	 * @param action   the {@link Action}
	 * @param userId   the User-ID of the author
	 * @param userName the name of the author
	 * @param edgeId   the Edge-ID of the site
	 * @param params   {@code basedOn}, and {@code snapshot}, {@code secrets}, or
	 *                 {@code template} and {@code values}
	 * @return as for {@link #submit}
	 * @throws OpenemsNamedException if it cannot be stored or recorded
	 */
	public JsonObject submit(Action action, String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException;

	/** What can be done with a snapshot or a template. */
	public enum Action {
		RESTORE_SNAPSHOT, LOAD_TEMPLATE, ENTER_SECRETS, RELEASE_CONTROLLERS
	}

	/**
	 * Gets the active configuration from Edge, without secrets.
	 *
	 * @param userId   the User-ID of the user
	 * @param userName the name of the user
	 * @param edgeId   the Edge-ID of the site
	 * @return the {@code snapshot}
	 * @throws OpenemsNamedException if Edge is offline, if a secret would appear in the
	 *                               snapshot, or if the export cannot be recorded
	 */
	public JsonObject exportSnapshot(String userId, String userName, String edgeId) throws OpenemsNamedException;

	/**
	 * Makes a template for similar sites from the active configuration.
	 *
	 * @param userId   the User-ID of the user
	 * @param userName the name of the user
	 * @param edgeId   the Edge-ID of the site
	 * @param params   {@code mark} and {@code unmark}, both optional
	 * @return the {@code template}
	 * @throws OpenemsNamedException as for {@link #exportSnapshot}, or if a mark does
	 *                               not fit
	 */
	public JsonObject makeTemplate(String userId, String userName, String edgeId, JsonObject params)
			throws OpenemsNamedException;

	/**
	 * Ends an update that was not sent yet.
	 *
	 * @param userId the User-ID of the user who withdraws it
	 * @param edgeId the Edge-ID of the site
	 * @param params {@code updateId}
	 * @return the update
	 * @throws OpenemsNamedException if it was sent already, or cannot be withdrawn
	 */
	public JsonObject withdraw(String userId, String edgeId, JsonObject params) throws OpenemsNamedException;

	/**
	 * Gets the updates of a site, the newest first.
	 *
	 * @param edgeId the Edge-ID of the site
	 * @param params {@code limit}, optional
	 * @return the updates
	 * @throws OpenemsNamedException if they cannot be read
	 */
	public JsonObject getUpdates(String edgeId, JsonObject params) throws OpenemsNamedException;

	/**
	 * Gets the configuration that Edge reported last, without secrets, and its
	 * version.
	 *
	 * @param edgeId the Edge-ID of the site
	 * @param params {@code since}, optional: only versions after this one
	 * @return the configuration
	 * @throws OpenemsNamedException if it cannot be read
	 */
	public JsonObject getConfiguration(String edgeId, JsonObject params) throws OpenemsNamedException;

}
