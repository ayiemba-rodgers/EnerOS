package io.eneros.edge.access;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.cm.ConfigurationAdmin;

import io.eneros.edge.configstore.api.Secrets;

/** Checks if a configured value of a setting holds a secret, for example in an address. */
final class ConfiguredValues implements BiPredicate<String, String> {

	private final BundleContext context;

	ConfiguredValues(BundleContext context) {
		this.context = context;
	}

	@Override
	public boolean test(String pid, String setting) {
		final var reference = this.context.getServiceReference(ConfigurationAdmin.class);
		if (reference == null) {
			return false; // nothing is configured
		}
		try {
			final var configurations = this.context.getService(reference)
					.listConfigurations("(|(service.factoryPid=" + pid + ")(service.pid=" + pid + "))");
			return configurations != null && Arrays.stream(configurations) //
					.map(c -> c.getProperties()).filter(Objects::nonNull) //
					.map(p -> p.get(setting)) //
					.anyMatch(ConfiguredValues::isSecret);
		} catch (IOException | InvalidSyntaxException e) {
			return true; // unknown, so hide it
		}
	}

	private static boolean isSecret(Object value) {
		return switch (value) {
		case String text -> Secrets.isInText(text);
		case String[] texts -> List.of(texts).stream().anyMatch(Secrets::isInText);
		case null, default -> false;
		};
	}
}
