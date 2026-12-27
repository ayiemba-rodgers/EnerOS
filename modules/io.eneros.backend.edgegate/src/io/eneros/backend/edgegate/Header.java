package io.eneros.backend.edgegate;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** The HTTP header that opens an Edge connection. */
final class Header {

	private static final int MAX_LENGTH = 8192;
	private static final String KEY = "apikey";

	private final List<String> lines;

	private Header(List<String> lines) {
		this.lines = lines;
	}

	/**
	 * Reads the header and nothing after it.
	 *
	 * @param socket  the connection
	 * @param timeout the longest time for the whole header
	 * @return the header
	 * @throws IOException if the header is too long, too slow, or not complete
	 */
	static Header read(Socket socket, Duration timeout) throws IOException {
		final var end = System.nanoTime() + timeout.toNanos();
		final var in = socket.getInputStream();
		final var bytes = new ByteArrayOutputStream();
		var matched = 0; // of the empty line \r\n\r\n
		while (matched < 4) {
			// The socket has a timeout for each read only, so a slow sender could hold it for hours
			final var left = Duration.ofNanos(end - System.nanoTime()).toMillis();
			if (left <= 0) {
				throw new SocketTimeoutException("header too slow");
			}
			socket.setSoTimeout((int) left);
			final var b = in.read();
			if (b < 0) {
				throw new IOException("header not complete");
			}
			if (bytes.size() >= MAX_LENGTH) {
				throw new IOException("header too long");
			}
			bytes.write(b);
			matched = b == (matched % 2 == 0 ? '\r' : '\n') ? matched + 1 : b == '\r' ? 1 : 0;
		}
		socket.setSoTimeout(0);
		return parse(bytes.toString(ISO_8859_1));
	}

	static Header parse(String text) {
		return new Header(List.of(text.substring(0, text.length() - 4).split("\r\n", -1)));
	}

	/**
	 * Gets the identity key.
	 *
	 * @return the key; empty if there is not exactly one, or if the Edge listener
	 *         could read the header in another way
	 */
	Optional<String> key() {
		String result = null;
		for (var line : this.lines) {
			if (line.isEmpty() || line.startsWith(" ") || line.startsWith("\t") //
					|| line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
				return Optional.empty();
			}
			if (isKey(line)) {
				if (result != null) {
					return Optional.empty();
				}
				result = line.substring(line.indexOf(':') + 1).strip();
			}
		}
		return Optional.ofNullable(result).filter(k -> !k.isEmpty());
	}

	/** The same header with another key. */
	byte[] withKey(String key) {
		final var result = new StringBuilder();
		for (var line : this.lines) {
			result.append(isKey(line) ? KEY + ": " + key : line).append("\r\n");
		}
		return result.append("\r\n").toString().getBytes(ISO_8859_1);
	}

	private static boolean isKey(String line) {
		final var colon = line.indexOf(':');
		return colon > 0 && line.substring(0, colon).strip().equalsIgnoreCase(KEY);
	}
}
