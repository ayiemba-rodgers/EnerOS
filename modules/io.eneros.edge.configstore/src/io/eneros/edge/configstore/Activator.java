package io.eneros.edge.configstore;

import java.nio.file.Path;
import java.util.Hashtable;

import org.apache.felix.cm.PersistenceManager;
import org.apache.felix.cm.file.FilePersistenceManager;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

/**
 * Offers the EnerOS configuration store to Felix, the framework under OpenEMS.
 * Felix uses it, and waits for it at the start, if {@code felix.cm.pm} is set to
 * {@code eneros}. See the Detailed Design Document, section 11.4.
 */
public final class Activator implements BundleActivator {

	static final String STORE_SETTING = "felix.cm.pm";
	static final String STORE_NAME = "eneros";

	@Override
	public void start(BundleContext context) {
		if (!STORE_NAME.equals(context.getProperty(STORE_SETTING))) {
			return; // Felix uses its own store. ConfigVersions raises the alarm.
		}
		final var data = context.getProperty("openems.data.dir");
		final var folder = data == null || data.isBlank() ? context.getDataFile("versions").toPath()
				: Path.of(data, "eneros", "configuration");
		final var store = new VersionStore(new FilePersistenceManager(context, context.getProperty("felix.cm.dir")),
				folder);
		final var properties = new Hashtable<String, Object>();
		properties.put(PersistenceManager.PROPERTY_NAME, STORE_NAME);
		context.registerService(new String[] { PersistenceManager.class.getName(), VersionStore.class.getName() },
				store, properties);
	}

	@Override
	public void stop(BundleContext context) {
		// Felix takes back the service
	}
}
