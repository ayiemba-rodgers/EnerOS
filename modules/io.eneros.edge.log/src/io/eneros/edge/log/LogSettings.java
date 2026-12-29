package io.eneros.edge.log;

import java.nio.file.Path;
import java.util.Dictionary;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Adds the log files to the log settings of OpenEMS. The console log stays as it
 * is, except for the entries about REST requests: they hold the start of the
 * request, which can be a secret.
 *
 * @param siteId    the site, or empty if it is not set
 * @param files     the number of files
 * @param megabytes the size of a file
 * @param isValid   false if a default replaces a setting
 */
record LogSettings(String siteId, int files, int megabytes, boolean isValid) {

	static final int DEFAULT_FILES = 10;
	static final int DEFAULT_MEGABYTES = 10;

	/** The configuration of the log in Felix. */
	static final String PID = "org.ops4j.pax.logging";
	/** Is set if the log settings are in a file of their own. */
	static final String FILE_OF_ITS_OWN = PID + ".log4j2.config.file";
	/** Only this logger writes to the files. */
	static final String LOGGER = "io.eneros.logfile";
	static final String FILE_NAME = "edge.log";

	private static final String REST = "io.openems.edge.controller.api.rest.RestHandler";
	private static final String APPENDER = "log4j2.appender.enerosfile.";

	static LogSettings of(String siteId, int files, int megabytes) {
		final var areFilesValid = files >= 2 && files <= 100;
		final var isSizeValid = megabytes >= 1 && megabytes <= 100;
		// The parts of an entry are separated by spaces
		final var site = siteId == null ? "" : siteId.strip().replaceAll("[\\s\\p{Cntrl}]+", "_");
		return new LogSettings(site, areFilesValid ? files : DEFAULT_FILES,
				isSizeValid ? megabytes : DEFAULT_MEGABYTES, areFilesValid && isSizeValid);
	}

	/** Adds or corrects the settings of the files, and returns true if something changed. */
	boolean addFiles(Dictionary<String, Object> settings, Path folder) {
		return put(settings, this.toMap(folder));
	}

	/** Switches off the entries about REST requests, also on the console. */
	static boolean hideRequests(Dictionary<String, Object> settings) {
		return put(settings, Map.of("log4j2.logger.enerosrest.name", REST, "log4j2.logger.enerosrest.level", "WARN"));
	}

	private static boolean put(Dictionary<String, Object> settings, Map<String, String> values) {
		var changed = false;
		for (var value : values.entrySet()) {
			changed |= !value.getValue().equals(settings.put(value.getKey(), value.getValue()));
		}
		return changed;
	}

	private Map<String, String> toMap(Path folder) {
		final var result = new LinkedHashMap<String, String>();
		result.put(APPENDER + "type", "RollingFile");
		result.put(APPENDER + "name", "enerosfile");
		result.put(APPENDER + "fileName", folder.resolve(FILE_NAME).toString());
		result.put(APPENDER + "filePattern", folder.resolve("edge-%i.log.gz").toString());
		result.put(APPENDER + "layout.type", "PatternLayout");
		result.put(APPENDER + "layout.charset", "UTF-8");
		result.put(APPENDER + "layout.pattern", "%m%n");
		result.put(APPENDER + "policies.type", "Policies");
		result.put(APPENDER + "policies.size.type", "SizeBasedTriggeringPolicy");
		result.put(APPENDER + "policies.size.size", this.megabytes + "MB");
		result.put(APPENDER + "strategy.type", "DefaultRolloverStrategy");
		// The file in use counts too. The newest of the others has the number 1
		result.put(APPENDER + "strategy.max", String.valueOf(this.files - 1));
		result.put(APPENDER + "strategy.fileIndex", "min");
		result.put("log4j2.logger.enerosfile.name", LOGGER);
		result.put("log4j2.logger.enerosfile.level", "INFO");
		result.put("log4j2.logger.enerosfile.additivity", "false");
		result.put("log4j2.logger.enerosfile.appenderRef.file.ref", "enerosfile");
		return result;
	}
}
