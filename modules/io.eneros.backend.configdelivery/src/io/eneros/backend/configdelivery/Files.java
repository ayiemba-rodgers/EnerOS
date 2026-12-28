package io.eneros.backend.configdelivery;

import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;

/** Writes files that only the Backend user can read, and that survive a power cut. */
final class Files {

	private Files() {
	}

	static void createFolder(Path folder) throws IOException {
		java.nio.file.Files.createDirectories(folder);
		restrict(folder, "rwx------");
	}

	/** Replaces a file in one step: a reader sees the old or the new content. */
	static void replace(Path file, String content) throws IOException {
		final var tmp = file.resolveSibling(file.getFileName() + ".tmp");
		write(tmp, content, CREATE, WRITE, TRUNCATE_EXISTING);
		java.nio.file.Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		syncFolder(file.getParent());
	}

	static void append(Path file, String line) throws IOException {
		write(file, line + "\n", CREATE, WRITE, APPEND);
	}

	private static void write(Path file, String content, OpenOption... options) throws IOException {
		try (var channel = FileChannel.open(file, options)) {
			restrict(file, "rw-------");
			final var bytes = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
			while (bytes.hasRemaining()) {
				channel.write(bytes);
			}
			channel.force(true);
		}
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
			java.nio.file.Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions));
		} catch (UnsupportedOperationException e) {
			// not a POSIX file system, for example Windows
		}
	}
}
