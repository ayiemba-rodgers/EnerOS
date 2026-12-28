package io.eneros.edge.access;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.BiPredicate;

import org.osgi.framework.Bundle;
import org.osgi.service.metatype.AttributeDefinition;
import org.osgi.service.metatype.MetaTypeInformation;
import org.osgi.service.metatype.MetaTypeService;
import org.osgi.service.metatype.ObjectClassDefinition;

import io.eneros.edge.configstore.api.Secrets;

/**
 * Describes the settings of all modules, and marks each secret as a password.
 * OpenEMS then hides its value in the configuration, and makes no Channel for
 * it.
 */
final class SecretSettings implements MetaTypeService {

	private final MetaTypeService original;
	/** By PID and setting: true if a configured value holds a secret. */
	private final BiPredicate<String, String> hasSecretValue;

	SecretSettings(MetaTypeService original, BiPredicate<String, String> hasSecretValue) {
		this.original = original;
		this.hasSecretValue = hasSecretValue;
	}

	@Override
	public MetaTypeInformation getMetaTypeInformation(Bundle bundle) {
		final var information = this.original.getMetaTypeInformation(bundle);
		return information == null ? null : new Information(information);
	}

	private final class Information implements MetaTypeInformation {
		private final MetaTypeInformation original;

		private Information(MetaTypeInformation original) {
			this.original = original;
		}

		@Override
		public ObjectClassDefinition getObjectClassDefinition(String id, String locale) {
			final var definition = this.original.getObjectClassDefinition(id, locale);
			return definition == null ? null : new Settings(id, definition);
		}

		@Override
		public String[] getPids() {
			return this.original.getPids();
		}

		@Override
		public String[] getFactoryPids() {
			return this.original.getFactoryPids();
		}

		@Override
		public Bundle getBundle() {
			return this.original.getBundle();
		}

		@Override
		public String[] getLocales() {
			return this.original.getLocales();
		}
	}

	private final class Settings implements ObjectClassDefinition {
		private final String pid;
		private final ObjectClassDefinition original;

		private Settings(String pid, ObjectClassDefinition original) {
			this.pid = pid;
			this.original = original;
		}

		@Override
		public AttributeDefinition[] getAttributeDefinitions(int filter) {
			final var settings = this.original.getAttributeDefinitions(filter);
			return settings == null ? null
					: Arrays.stream(settings).map(s -> this.isSecret(s) ? new Secret(s) : s)
							.toArray(AttributeDefinition[]::new);
		}

		private boolean isSecret(AttributeDefinition setting) {
			return setting.getType() == AttributeDefinition.STRING && (Secrets.isSecretName(setting.getID())
					|| SecretSettings.this.hasSecretValue.test(this.pid, setting.getID()));
		}

		@Override
		public String getID() {
			return this.original.getID();
		}

		@Override
		public String getName() {
			return this.original.getName();
		}

		@Override
		public String getDescription() {
			return this.original.getDescription();
		}

		@Override
		public InputStream getIcon(int size) throws IOException {
			return this.original.getIcon(size);
		}
	}

	private record Secret(AttributeDefinition original) implements AttributeDefinition {

		@Override
		public int getType() {
			return AttributeDefinition.PASSWORD;
		}

		@Override
		public String getID() {
			return this.original.getID();
		}

		@Override
		public String getName() {
			return this.original.getName();
		}

		@Override
		public String getDescription() {
			return this.original.getDescription();
		}

		@Override
		public int getCardinality() {
			return this.original.getCardinality();
		}

		@Override
		public String[] getOptionValues() {
			return this.original.getOptionValues();
		}

		@Override
		public String[] getOptionLabels() {
			return this.original.getOptionLabels();
		}

		@Override
		public String validate(String value) {
			return this.original.validate(value);
		}

		@Override
		public String[] getDefaultValue() {
			return this.original.getDefaultValue();
		}
	}
}
