package io.eneros.edge.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Hashtable;

import org.junit.jupiter.api.Test;

class LogSettingsTest {

	private static final Path FOLDER = Path.of("/data/eneros/log");
	private static final String FILE = "log4j2.appender.enerosfile.fileName";

	@Test
	void theFilesAreAddedOnce() {
		final var sut = LogSettings.of("site-a", 10, 10);
		final var settings = new Hashtable<String, Object>();
		settings.put("log4j2.appender.console.layout.pattern", "%m%n");
		assertTrue(sut.addFiles(settings, FOLDER));
		assertFalse(sut.addFiles(settings, FOLDER));
		assertEquals("%m%n", settings.get("log4j2.appender.console.layout.pattern"));
		assertEquals(FOLDER.resolve("edge.log").toString(), settings.get(FILE));
		assertEquals("10MB", settings.get("log4j2.appender.enerosfile.policies.size.size"));
		assertEquals("9", settings.get("log4j2.appender.enerosfile.strategy.max"));
	}

	@Test
	void theEntriesAboutRestRequestsAreSwitchedOff() {
		final var settings = new Hashtable<String, Object>();
		assertTrue(LogSettings.hideRequests(settings));
		assertFalse(LogSettings.hideRequests(settings));
		assertEquals("WARN", settings.get("log4j2.logger.enerosrest.level"));
	}

	/** A template or snapshot can bring the folder of another gateway. */
	@Test
	void otherValuesAreCorrected() {
		final var settings = new Hashtable<String, Object>();
		LogSettings.of("", 10, 10).addFiles(settings, Path.of("/other"));
		assertTrue(LogSettings.of("", 10, 10).addFiles(settings, FOLDER));
		assertEquals(FOLDER.resolve("edge.log").toString(), settings.get(FILE));
	}

	@Test
	void aDefaultReplacesAValueThatIsNotValid() {
		assertEquals(new LogSettings("", 10, 10, false), LogSettings.of(null, 1, 10));
		assertEquals(new LogSettings("", 10, 10, false), LogSettings.of(" ", 10, 0));
		assertEquals(new LogSettings("", 2, 100, true), LogSettings.of("", 2, 100));
	}

	@Test
	void theSiteIsOneWord() {
		assertEquals("my_site", LogSettings.of(" my \n site ", 10, 10).siteId());
	}
}
