package io.eneros.backend.audit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.READ;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

/** Adds records to the audit files. Only the user of Backend can read them. */
final class AuditFiles {

	private static final int LAST_PART = 64 * 1024;

	private final Logger log = LoggerFactory.getLogger(AuditFiles.class);
	private final Path folder;
	private final Clock clock;

	/** The newest file, its length after the last record, and that record. */
	private YearMonth month;
	private long length;
	private long seq;
	private String hash = Chain.START;

	/**
	 * Opens the folder. Nothing is written until the first record.
	 *
	 * @param folder the folder
	 * @param clock  the clock, in UTC
	 * @throws IOException if the folder cannot be read
	 */
	AuditFiles(Path folder, Clock clock) throws IOException {
		this.folder = folder;
		this.clock = clock;
		Files.createDirectories(folder);
		restrict(folder, "rwx------");
		this.findEnd();
	}

	/** Finds the last record. Removes a line that a power cut has stopped, because it was never confirmed. */
	private void findEnd() throws IOException {
		final var files = Chain.files(this.folder);
		while (!files.isEmpty()) {
			final var newest = files.pollLastEntry();
			try (var channel = FileChannel.open(newest.getValue(), READ, WRITE)) {
				final var size = channel.size();
				final var part = ByteBuffer.allocate((int) Math.min(size, LAST_PART));
				while (part.hasRemaining() && channel.read(part, size - part.capacity() + part.position()) >= 0) {
					// read on
				}
				final var bytes = part.array();
				var end = bytes.length;
				while (end > 0 && bytes[end - 1] != '\n') {
					end--;
				}
				if (end < bytes.length) {
					this.log.warn("Removed an incomplete line at the end of {}", newest.getValue().getFileName());
					channel.truncate(size - bytes.length + end);
					channel.force(true);
				}
				if (end == 0) {
					continue; // no record in this file
				}
				var start = end - 1;
				while (start > 0 && bytes[start - 1] != '\n') {
					start--;
				}
				final var line = new String(bytes, start, end - 1 - start, UTF_8);
				final var link = Chain.parse(line);
				if (link == null) {
					this.log.error("ALARM: The last audit record in {} is damaged", newest.getValue().getFileName());
				}
				this.month = newest.getKey();
				this.length = size - bytes.length + end;
				this.seq = link == null ? this.seq : link.seq();
				this.hash = Chain.hash(line);
				return;
			}
		}
	}

	/**
	 * Adds a record. It is on disk when the method returns.
	 *
	 * @param content the fields after the number and hash; at least one
	 * @throws IOException if it cannot be written. The files are then unchanged
	 */
	synchronized void append(JsonObject content) throws IOException {
		if (this.month != null) {
			final var newest = this.folder.resolve(Chain.fileName(this.month));
			if (!Files.exists(newest) || Files.size(newest) != this.length) {
				this.log.error("ALARM: {} was changed by another program", newest.getFileName());
				this.month = null;
				this.findEnd();
				final var notice = new JsonObject();
				notice.addProperty("time", this.clock.instant().toString());
				notice.addProperty("type", "AUDIT");
				notice.addProperty("operation", "found a file changed by another program");
				notice.addProperty("subject", newest.getFileName().toString());
				notice.addProperty("result", "FAILED");
				this.add(notice);
			}
		}
		this.add(content);
	}

	private void add(JsonObject content) throws IOException {
		// A clock that goes back must not continue an older file
		final var now = YearMonth.now(this.clock);
		final var target = this.month == null || now.isAfter(this.month) ? now : this.month;
		final var isNew = !target.equals(this.month);
		final var file = this.folder.resolve(Chain.fileName(target));
		final var line = "{\"seq\":" + (this.seq + 1) + ",\"prev\":\"" + this.hash + "\"," //
				+ content.toString().substring(1);
		final var bytes = ByteBuffer.wrap((line + "\n").getBytes(UTF_8));
		try (var channel = FileChannel.open(file, CREATE, WRITE)) {
			if (isNew) {
				restrict(file, "rw-------");
			}
			final var start = channel.size();
			try {
				channel.position(start);
				while (bytes.hasRemaining()) {
					channel.write(bytes);
				}
				channel.force(true);
			} catch (IOException e) {
				channel.truncate(start); // for example, the disk is full
				throw e;
			}
			this.length = channel.position();
		}
		if (isNew) {
			syncFolder(this.folder);
		}
		this.month = target;
		this.seq++;
		this.hash = Chain.hash(line);
	}

	/** Gets the number and hash of the last record. */
	synchronized String reference() {
		return this.seq + ":" + this.hash;
	}

	/**
	 * Deletes the files that hold only records older than some months.
	 *
	 * @param months the number of months
	 * @return the names of the deleted files
	 * @throws IOException if a file cannot be deleted
	 */
	synchronized List<String> deleteOlderThan(int months) throws IOException {
		final var result = new ArrayList<String>();
		final var oldest = YearMonth.now(this.clock).minusMonths(months);
		for (var file : Chain.files(this.folder).entrySet()) {
			if (file.getKey().isBefore(oldest) && !file.getKey().equals(this.month)) {
				Files.delete(file.getValue());
				result.add(file.getValue().getFileName().toString());
			}
		}
		return result;
	}

	/** Replaces a small file in one step. */
	static void replace(Path file, String content) throws IOException {
		final var tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (var channel = FileChannel.open(tmp, CREATE, WRITE)) {
			restrict(tmp, "rw-------");
			channel.truncate(0);
			final var bytes = ByteBuffer.wrap(content.getBytes(UTF_8));
			while (bytes.hasRemaining()) {
				channel.write(bytes);
			}
			channel.force(true);
		}
		Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		syncFolder(file.getParent());
	}

	private static void syncFolder(Path folder) {
		try (var channel = FileChannel.open(folder)) {
			channel.force(true);
		} catch (IOException e) {
			// not supported on every system, for example Windows
		}
	}

	private static void restrict(Path path, String permissions) throws IOException {
		try {
			Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions));
		} catch (UnsupportedOperationException e) {
			// not a POSIX file system, for example Windows
		}
	}
}
