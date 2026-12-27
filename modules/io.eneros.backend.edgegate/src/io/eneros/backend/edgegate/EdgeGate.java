package io.eneros.backend.edgegate;

import java.io.IOException;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EdgeAccess;

/**
 * Runs the {@link Gate} with the keys of the EnerOS directory. See the Security
 * and Access Control Plan, section 7.2.
 *
 * <p>
 * It stops with the directory, which closes all Edge connections.
 */
@Designate(ocd = Config.class, factory = false)
@Component(//
		name = "EnerOS.EdgeGate", //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		immediate = true //
)
public final class EdgeGate {

	private final Logger log = LoggerFactory.getLogger(EdgeGate.class);
	private final Gate gate;
	private final Runnable endCallback;

	/** Optional: an Edge must stay connected even if the audit store has a problem. */
	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
	private volatile AuditLog audit;

	@Activate
	public EdgeGate(Config config, @Reference Directory directory, @Reference EdgeAccess access) throws IOException {
		try {
			this.gate = new Gate(config.port(), access.getListenerUri(), directory::getEdgeIdForKey,
					access::getListenerKey, this::onConnection);
		} catch (IOException | IllegalArgumentException e) {
			this.log.error("The Edge gate cannot start on port {}. No Edge can connect: {}", config.port(),
					e.getMessage());
			throw e;
		}
		// Before the first connection, so that no change is missed
		this.endCallback = access.onKeyChange(this.gate::disconnect);
		this.gate.start();
		this.log.info("The Edge gate is open on port {}", config.port());
	}

	private void onConnection(String edgeId, Gate.What what) {
		final var log = this.audit;
		if (log != null) {
			final var refused = what == Gate.What.REFUSE;
			log.recordRepeated(new AuditEvent(Type.EDGE_CONNECTION, refused ? "unknown Edge" : edgeId, edgeId, null,
					refused ? Gate.What.CONNECT.name() : what.name(), null, refused ? Result.REFUSED : Result.SUCCEEDED,
					refused ? "NO_VALID_KEY" : null));
		}
	}

	@Deactivate
	void deactivate() {
		this.gate.close();
		this.endCallback.run();
		this.log.info("The Edge gate is closed");
	}
}
