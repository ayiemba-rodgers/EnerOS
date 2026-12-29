package io.eneros.edge.log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.ops4j.pax.logging.spi.PaxAppender;
import org.ops4j.pax.logging.spi.PaxLoggingEvent;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ConfigurationEvent;
import org.osgi.service.cm.ConfigurationListener;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.openems.common.OpenemsConstants;

/**
 * Gets every log entry of this Edge and writes it to the log files. It starts
 * before the OpenEMS modules, so that their first entries are in the files too.
 */
@Component(name = "EnerOS.LogFiles", configurationPid = "EnerOS.Log", immediate = true, //
		service = { LogFiles.class, PaxAppender.class, ConfigurationListener.class }, //
		property = "org.ops4j.pax.logging.appender.name=EnerOS.Log")
public class LogFiles implements PaxAppender, ConfigurationListener {

	/** This much space must be free, or the files count as not written. */
	private static final long MIN_FREE_BYTES = 1024 * 1024;
	private static final int CHECK_EVERY_SECONDS = 10;
	/** OpenEMS shows a failing Controller nowhere else, not in its Channel RunFailed. */
	private static final String CYCLE = "io.openems.edge.core.cycle.CycleWorker";
	private static final Pattern FAILURE = Pattern.compile("Error in Cycle-Step \\[Controller \\[(.+?)\\]\\]: (.*)",
			Pattern.DOTALL);

	private final Logger log = LoggerFactory.getLogger(LogFiles.class);
	private final Logger file = LoggerFactory.getLogger(LogSettings.LOGGER);
	private final Entries entries = new Entries(System::nanoTime);
	private final Map<String, String> failures = new ConcurrentHashMap<>();
	private final Path folder = Path.of(OpenemsConstants.getOpenemsDataDir(), "eneros", "log").toAbsolutePath();
	private final ConfigurationAdmin cm;
	private final Thread thread;

	private volatile LogSettings settings;
	private volatile String fault;
	private boolean isFileMissing;
	/** Without the settings of the files, the lines would go to the console. */
	private volatile boolean areFilesSet;

	@Activate
	public LogFiles(@Reference ConfigurationAdmin cm, Config config) {
		this.cm = cm;
		this.modified(config);
		this.thread = Thread.ofPlatform().daemon().name("EnerOS.Log").start(this::run);
	}

	@Modified
	final void modified(Config config) {
		this.settings = LogSettings.of(config.siteId(), config.files(), config.megabytesPerFile());
		this.entries.setSite(this.settings.siteId());
		this.check();
	}

	@Deactivate
	void deactivate() {
		this.thread.interrupt();
		this.write(this.entries.summaries(System.currentTimeMillis(), true));
	}

	private void run() {
		for (var second = 1;; second++) {
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {
				return;
			}
			try {
				this.write(this.entries.summaries(System.currentTimeMillis(), false));
				if (second % CHECK_EVERY_SECONDS == 0) {
					this.check();
				}
			} catch (RuntimeException e) {
				this.log.error("The log files cannot be checked: {}", e.toString());
			}
		}
	}

	LogSettings settings() {
		return this.settings;
	}

	/** Returns why the log files are not written, or null if they are. */
	String fault() {
		return this.fault;
	}

	/** Returns the Controllers that failed since the last call, with the reason. */
	Map<String, String> takeFailures() {
		final var result = Map.copyOf(this.failures);
		result.forEach(this.failures::remove);
		return result;
	}

	// ---- log settings ----

	/** OpenEMS writes its own settings at its first start, and a restore can replace them. */
	@Override
	public void configurationEvent(ConfigurationEvent event) {
		if (event.getType() == ConfigurationEvent.CM_UPDATED && LogSettings.PID.equals(event.getPid())) {
			this.check();
		}
	}

	private void check() {
		final var fault = this.findFault();
		final var before = this.fault;
		this.fault = fault;
		if (fault != null && !fault.equals(before)) {
			this.log.error("The log files are not written: {}", fault);
		} else if (fault == null && before != null) {
			this.log.info("The log files are written again");
		}
	}

	private synchronized String findFault() {
		try {
			final var folderFault = this.findFolderFault();
			final var config = this.cm.getConfiguration(LogSettings.PID, null);
			final var properties = config.getProperties();
			if (properties == null) {
				return folderFault; // OpenEMS has not written the settings yet
			}
			if (properties.get(LogSettings.FILE_OF_ITS_OWN) != null) {
				return "the log settings are in a file of their own (openems.log.config.path)";
			}
			var isChanged = LogSettings.hideRequests(properties);
			// With a wrong folder, the stored settings stay, and only the console log works
			final var areFilesAdded = folderFault == null && this.settings.addFiles(properties, this.folder);
			isChanged |= areFilesAdded;
			if (isChanged) {
				config.update(properties);
			}
			if (folderFault != null) {
				return folderFault;
			}
			this.areFilesSet = true;
			return areFilesAdded ? null : this.findFileFault(); // a new file follows in a moment
		} catch (IOException | RuntimeException e) {
			return e.toString();
		}
	}

	private String findFolderFault() {
		try {
			if (!Files.isDirectory(this.folder)) {
				Files.createDirectories(this.folder);
			}
			protect(this.folder);
			if (!Files.isWritable(this.folder)) {
				return this.folder + " cannot be written";
			}
			return Files.getFileStore(this.folder).getUsableSpace() < MIN_FREE_BYTES ? "the disk is full" : null;
		} catch (IOException e) {
			return this.folder + " cannot be used: " + e;
		}
	}

	private String findFileFault() {
		// At the change to a new file, there is none for a moment
		final var isExpected = this.fault == null && !this.isFileMissing;
		this.isFileMissing = !Files.exists(this.folder.resolve(LogSettings.FILE_NAME));
		return this.isFileMissing && !isExpected
				? LogSettings.FILE_NAME + " does not exist any more. Restart Edge to get a new one"
				: null;
	}

	/** The log holds names of users. */
	private static void protect(Path folder) throws IOException {
		try {
			final var onlyOwner = PosixFilePermissions.fromString("rwx------");
			if (!Files.getPosixFilePermissions(folder).equals(onlyOwner)) {
				Files.setPosixFilePermissions(folder, onlyOwner);
			}
		} catch (UnsupportedOperationException e) {
			// Windows, only for development
		}
	}

	// ---- entries ----

	@Override
	public void doAppend(PaxLoggingEvent event) {
		final var logger = event.getLoggerName();
		if (LogSettings.LOGGER.equals(logger)) {
			return;
		}
		final var text = String.valueOf(event.getMessage());
		if (CYCLE.equals(logger)) {
			failureOf(text).ifPresent(f -> this.failures.put(f.getKey(), f.getValue()));
		}
		this.write(this.entries.of(event.getTimeStamp(), String.valueOf(event.getLevel()), String.valueOf(logger), text,
				event.getThrowableStrRep()));
	}

	/** Returns the Controller and the reason, if OpenEMS reports a failure of one. */
	static Optional<Map.Entry<String, String>> failureOf(String text) {
		final var m = FAILURE.matcher(text);
		return m.matches() ? Optional.of(Map.entry(m.group(1), m.group(2))) : Optional.empty();
	}

	private void write(List<String> lines) {
		if (this.areFilesSet && !lines.isEmpty()) {
			this.file.info("{}", String.join(System.lineSeparator(), lines));
		}
	}
}
