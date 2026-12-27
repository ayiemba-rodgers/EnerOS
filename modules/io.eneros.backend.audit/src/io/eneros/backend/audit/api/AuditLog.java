package io.eneros.backend.audit.api;

import org.osgi.annotation.versioning.ProviderType;

import io.openems.common.exceptions.OpenemsException;

/** Records security events. See the Security and Access Control Plan, section 18. */
@ProviderType
public interface AuditLog {

	/**
	 * Records an event. It is on disk when the method returns.
	 *
	 * @param event the {@link AuditEvent}
	 * @throws OpenemsException if it cannot be recorded. An action that changes
	 *                          something shall then not be done
	 */
	public void record(AuditEvent event) throws OpenemsException;

	/**
	 * Records an event that somebody can cause many times, such as a refused
	 * request. The first one is recorded at once. Equal ones that follow are counted,
	 * and recorded together once a minute, so that nobody can fill the disk.
	 *
	 * @param event the {@link AuditEvent}
	 */
	public void recordRepeated(AuditEvent event);

}
