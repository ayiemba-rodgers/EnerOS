package io.eneros.backend.directory.api;

import java.net.URI;
import java.util.Optional;
import java.util.function.Consumer;

import org.osgi.annotation.versioning.ProviderType;

/**
 * What the Edge gate needs to pass a checked connection on to the Edge
 * listener. For the Edge gate only.
 */
@ProviderType
public interface EdgeAccess {

	/**
	 * Gets the address of the Edge listener.
	 *
	 * @return the address
	 */
	public URI getListenerUri();

	/**
	 * Gets the internal key that the Edge listener accepts for an Edge. It is new at
	 * every start of the directory, and shall not leave the Backend host.
	 *
	 * @param edgeId the Edge-ID
	 * @return the internal key, or empty if the Edge is not registered
	 */
	public Optional<String> getListenerKey(String edgeId);

	/**
	 * Calls back with the Edge-ID each time the identity key of an Edge was issued,
	 * replaced, or revoked. The change is stored and applies before the call, and the
	 * method that made the change returns only after the call.
	 *
	 * @param callback called in the thread that made the change
	 * @return ends the calls
	 */
	public Runnable onKeyChange(Consumer<String> callback);

}
