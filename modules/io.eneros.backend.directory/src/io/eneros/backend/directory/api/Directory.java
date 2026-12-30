package io.eneros.backend.directory.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import org.osgi.annotation.versioning.ProviderType;

import io.openems.common.exceptions.OpenemsException;

/**
 * Sites, Edge identity keys, and the roles of each user on each site.
 *
 * <p>
 * The directory does not check whether the actor may make a change. The caller
 * shall do that before it calls a method that changes the directory. Every
 * change is stored and recorded before the method returns.
 */
@ProviderType
public interface Directory {

	/**
	 * Who has access to a site.
	 *
	 * @param site   the {@link Site}
	 * @param hasKey true if the Edge has a valid identity key
	 * @param roles  the User-ID of each user with a role, and the roles
	 */
	public record Access(Site site, boolean hasKey, Map<String, Set<EnerosRole>> roles) {
	}

	/**
	 * A change of the directory, without the value of a key.
	 *
	 * @param revision the number of the change
	 * @param time     when it was made
	 * @param actor    who made it
	 * @param action   what was changed
	 * @param edgeId   the Edge-ID of the site
	 * @param userId   the user who got or lost a role, or null
	 * @param role     the role, or null
	 */
	public record Change(long revision, Instant time, String actor, String action, String edgeId, String userId,
			String role) {
	}

	/**
	 * Gets all registered sites.
	 *
	 * @return the sites, sorted by Edge-ID
	 */
	public List<Site> getSites();

	/**
	 * Gets the roles of a user on a site.
	 *
	 * @param userId the ID of the user in Keycloak ("sub")
	 * @param edgeId the Edge-ID of the site
	 * @return the roles; empty if the user has no access
	 */
	public Set<EnerosRole> getRoles(String userId, String edgeId);

	/**
	 * Gets who has access to a site.
	 *
	 * @param edgeId the Edge-ID of the site
	 * @return the {@link Access}, or empty if the site is not registered
	 */
	public Optional<Access> getAccess(String edgeId);

	/**
	 * Gets the recorded changes.
	 *
	 * @param afterRevision only changes with a higher number
	 * @return the changes, oldest first
	 * @throws OpenemsException if they cannot be read
	 */
	public List<Change> getChanges(long afterRevision) throws OpenemsException;

	/**
	 * Calls back after each change.
	 *
	 * @param callback called in the thread that made the change
	 * @return ends the calls
	 */
	public Runnable onChange(Runnable callback);

	/**
	 * A request that was refused because of the role of the user, before it reached
	 * the permission check.
	 *
	 * @param userId  the User-ID
	 * @param edgeId  the Edge-ID as the user sent it, or null if the request names
	 *                none. The site may not exist
	 * @param request the method of the OpenEMS request
	 * @param hasRole true if the user has a role on the site, but not a sufficient one
	 */
	public record Refusal(String userId, String edgeId, String request, boolean hasRole) {
	}

	/**
	 * Gets told about each {@link Refusal}. OpenEMS answers some requests without the
	 * permission check, and asks only this module for the role.
	 *
	 * @param callback takes the refusal. It shall return quickly
	 * @return removes the callback
	 */
	public Runnable onRefusal(Consumer<Refusal> callback);

	/**
	 * Checks if a user is a Platform Administrator of at least one site.
	 *
	 * @param userId the ID of the user in Keycloak ("sub")
	 * @return true if so
	 */
	public boolean isPlatformAdministrator(String userId);

	/**
	 * Gets the Edge that an identity key belongs to.
	 *
	 * @param key the Edge identity key
	 * @return the Edge-ID, or empty if the key is not valid
	 */
	public Optional<String> getEdgeIdForKey(String key);

	/**
	 * Registers a site together with its first Platform Administrator, so that
	 * somebody can manage it. Its Edge has no identity key yet.
	 *
	 * @param actor         who makes the change
	 * @param site          the {@link Site}
	 * @param administrator the User-ID of the Platform Administrator
	 * @throws OpenemsException if the change is not valid or cannot be stored
	 */
	public void addSite(String actor, Site site, String administrator) throws OpenemsException;

	/**
	 * Creates the only valid identity key of an Edge. An earlier key is rejected
	 * from now on.
	 *
	 * @param actor  who makes the change
	 * @param edgeId the Edge-ID
	 * @return the key. It cannot be read again later
	 * @throws OpenemsException if the change is not valid or cannot be stored
	 */
	public String issueKey(String actor, String edgeId) throws OpenemsException;

	/**
	 * Revokes the identity key of an Edge.
	 *
	 * @param actor  who makes the change
	 * @param edgeId the Edge-ID
	 * @throws OpenemsException if the change is not valid or cannot be stored
	 */
	public void revokeKey(String actor, String edgeId) throws OpenemsException;

	/**
	 * Gives a user a role on a site.
	 *
	 * @param actor  who makes the change
	 * @param userId the ID of the user in Keycloak ("sub")
	 * @param edgeId the Edge-ID of the site
	 * @param role   the {@link EnerosRole}
	 * @throws OpenemsException if the change is not valid or cannot be stored
	 */
	public void addRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException;

	/**
	 * Removes a role of a user on a site. The last Platform Administrator of a site
	 * keeps that role, because nobody could manage the site afterwards.
	 *
	 * @param actor  who makes the change
	 * @param userId the ID of the user in Keycloak ("sub")
	 * @param edgeId the Edge-ID of the site
	 * @param role   the {@link EnerosRole}
	 * @throws OpenemsException if the change is not valid or cannot be stored
	 */
	public void removeRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException;

}
