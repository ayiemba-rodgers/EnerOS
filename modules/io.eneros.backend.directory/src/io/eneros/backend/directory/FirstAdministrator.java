package io.eneros.backend.directory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.backend.directory.api.Site;
import io.openems.common.exceptions.OpenemsException;

/**
 * Makes the first Platform Administrator from a file that
 * {@code openems/first-administrator.sh} writes on the Backend host. See the
 * Security and Access Control Plan, section 7.4.
 *
 * <p>
 * The folder of the directory belongs to the user of Backend, so only somebody
 * with access to the host can write the file.
 */
final class FirstAdministrator {

	static final String FILE = "first-administrator.properties";
	static final String ACTOR = "Backend host";

	private static final Logger LOG = LoggerFactory.getLogger(FirstAdministrator.class);

	private FirstAdministrator() {
	}

	/** Uses the file once. A file that cannot be used does not stop the directory. */
	static void apply(Path folder, DirectoryStore store) {
		final var file = folder.resolve(FILE);
		if (!java.nio.file.Files.exists(file)) {
			return;
		}
		try {
			final var values = new Properties();
			try (var reader = java.nio.file.Files.newBufferedReader(file)) {
				values.load(reader);
			}
			final var user = values.getProperty("user");
			final var site = new Site(values.getProperty("site"), values.getProperty("edge"),
					values.getProperty("name"));
			store.addFirstAdministrator(ACTOR, site, user);
			LOG.warn("User [{}] is now the first Platform Administrator, on [{}]", user, site.edgeId());
		} catch (IOException | IllegalArgumentException | OpenemsException e) {
			LOG.error("The first Platform Administrator was not added: {}", e.getMessage());
		}
		try {
			java.nio.file.Files.delete(file);
		} catch (IOException e) {
			LOG.error("{} cannot be deleted. Delete it by hand", file);
		}
	}
}
