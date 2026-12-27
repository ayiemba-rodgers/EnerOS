package io.eneros.backend.audit.api;

/**
 * Something that belongs in the audit record. It shall never hold a secret
 * value, and no text of an error message, because that can hold one. Everything
 * except the type, operation, and result can be null.
 *
 * @param type      the {@link Type}
 * @param actor     the ID of the user, or the name of the part of the system
 * @param edgeId    the Edge-ID of the site
 * @param component the Component-ID
 * @param operation what was done
 * @param subject   the user or object that was changed
 * @param result    the {@link Result}
 * @param detail    the reason of a refusal, or a role
 */
public record AuditEvent(Type type, String actor, String edgeId, String component, String operation, String subject,
		Result result, String detail) {

	public enum Type {
		/** Login and logout. */
		LOGIN,
		/** User accounts and passwords in Keycloak. */
		ACCOUNT,
		/** Requests of a user to a site. */
		REQUEST,
		/** Sites, roles, and Edge identity keys. */
		DIRECTORY,
		/** Connections of an Edge. */
		EDGE_CONNECTION,
		/** The audit store itself. */
		AUDIT
	}

	public enum Result {
		/** Allowed, but the outcome is not known yet. A second record gives it. */
		STARTED, //
		SUCCEEDED, //
		FAILED, //
		REFUSED
	}
}
