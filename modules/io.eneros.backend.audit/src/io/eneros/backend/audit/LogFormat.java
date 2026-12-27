package io.eneros.backend.audit;

import java.io.IOException;
import java.util.Collections;
import java.util.Dictionary;
import java.util.regex.Pattern;

import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.cm.ConfigurationListener;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes sure that text from a user cannot start a new line in the log, and that
 * no login token is written to it. It changes the pattern in the log settings: a
 * line break in a message is written as "\\n", a token as "***", and each line of
 * an error report after the first starts with "    | ". See the Security and
 * Access Control Plan, section 18.3.
 */
@Component(name = "EnerOS.LogFormat", immediate = true)
public final class LogFormat implements ConfigurationListener {

	static final String PID = "org.ops4j.pax.logging";
	private static final String FILE = "org.ops4j.pax.logging.log4j2.config.file";
	private static final Pattern PATTERN_NAME = Pattern.compile("log4j2\\.appender\\.(\\w+)\\.layout\\.pattern");
	/** The message as OpenEMS writes it, up to the end of the line. */
	private static final Pattern PLAIN = Pattern.compile("%(m|msg|message)(\\{nolookups\\})?%n");
	private static final String SAFE = "%replace{%enc{%m}{CRLF}}{eyJ[\\w-]+(\\.[\\w-]+)*}{***}%n"
			+ "%replace{%xEx}{(\\r?\\n|\\r)(?=.)}{$1    | }";

	private final Logger log = LoggerFactory.getLogger(LogFormat.class);
	private final ConfigurationAdmin cm;

	@Activate
	public LogFormat(@Reference ConfigurationAdmin cm) {
		this.cm = cm;
		this.check();
	}

	/** OpenEMS writes its own settings at its first start, maybe after this module. */
	@Override
	public void configurationEvent(ConfigurationEvent event) {
		if (event.getType() == ConfigurationEvent.CM_UPDATED && PID.equals(event.getPid())) {
			this.check();
		}
	}

	private synchronized void check() {
		try {
			final var config = this.cm.getConfiguration(PID, null);
			final var settings = config.getProperties();
			if (settings == null) {
				return; // OpenEMS has not written them yet
			}
			if (settings.get(FILE) != null) {
				this.log.warn("The log settings are in a file of their own. Its pattern must be the one of EnerOS.LogFormat");
			} else if (makeSafe(settings)) {
				config.update(settings);
			}
		} catch (IOException e) {
			this.log.error("The log settings cannot be changed: {}", e.toString());
		}
	}

	/** Changes each plain pattern, and returns true if there was one. */
	static boolean makeSafe(Dictionary<String, Object> settings) {
		var changed = false;
		for (var name : Collections.list(settings.keys())) {
			final var m = PATTERN_NAME.matcher(name);
			if (m.matches() && settings.get(name) instanceof String pattern) {
				final var safe = PLAIN.matcher(pattern).replaceFirst(java.util.regex.Matcher.quoteReplacement(SAFE));
				if (!safe.equals(pattern)) {
					settings.put(name, safe);
					// The pattern writes the error report itself
					settings.put("log4j2.appender." + m.group(1) + ".layout.alwaysWriteExceptions", "false");
					changed = true;
				}
			}
		}
		return changed;
	}
}
