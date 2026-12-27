package io.eneros.backend.edgegate;

import java.io.IOException;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

	@Activate
	public EdgeGate(Config config, @Reference Directory directory, @Reference EdgeAccess access) throws IOException {
		try {
			this.gate = new Gate(config.port(), access.getListenerUri(), directory::getEdgeIdForKey,
					access::getListenerKey);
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

	@Deactivate
	void deactivate() {
		this.gate.close();
		this.endCallback.run();
		this.log.info("The Edge gate is closed");
	}
}
