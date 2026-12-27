package io.eneros.backend.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Hashtable;

import org.junit.jupiter.api.Test;

class LogFormatTest {

	private static final String PATTERN = "log4j2.appender.console.layout.pattern";

	@Test
	void changesThePlainPatternOnce() {
		final var settings = new Hashtable<String, Object>();
		settings.put(PATTERN, "%d{ISO8601} [%-8.8t] %-5p [%-30.30c] %m%n");
		settings.put("log4j2.appender.paxosgi.type", "PaxOsgi");
		assertTrue(LogFormat.makeSafe(settings));
		final var pattern = (String) settings.get(PATTERN);
		assertTrue(pattern.startsWith("%d{ISO8601} [%-8.8t] %-5p [%-30.30c] %replace{%enc{%m}{CRLF}}{"), pattern);
		assertEquals("false", settings.get("log4j2.appender.console.layout.alwaysWriteExceptions"));
		assertFalse(LogFormat.makeSafe(settings));
		assertEquals(pattern, settings.get(PATTERN));
	}
}
