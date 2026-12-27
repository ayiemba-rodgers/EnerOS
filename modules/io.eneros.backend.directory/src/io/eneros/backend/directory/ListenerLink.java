package io.eneros.backend.directory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.openems.backend.common.edge.jsonrpc.UpdateMetadataCache;

/**
 * Keeps one connection to the Edge listener, so that a new list of Edges can
 * always be sent.
 *
 * <p>
 * The listener reads the list only when it connects to Backend, or when the
 * list arrives through the connection of an Edge. Making the listener connect
 * again is not safe: it can stay connected to the server that was just stopped
 * for some minutes, and the data of its Edges is lost.
 */
final class ListenerLink implements AutoCloseable {

	/** Appears in the list as an Edge. The underscore keeps it apart from every Edge-ID. */
	static final String ID = "_eneros_directory";

	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

	private final Logger log = LoggerFactory.getLogger(ListenerLink.class);
	private final HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
			.connectTimeout(CONNECT_TIMEOUT).build();
	private final URI uri;
	private final String key;
	private final Supplier<UpdateMetadataCache.Notification> list;
	private final Predicate<UpdateMetadataCache.Notification> send;
	private final Thread thread;

	private volatile boolean listChanged = false;

	/**
	 * Opens the link.
	 *
	 * @param uri  the address of the Edge listener, on the same host
	 * @param key  the internal key of {@link #ID}
	 * @param list provides the current list of Edges
	 * @param send sends the list through the connection of {@link #ID}; false if
	 *             OpenEMS does not know the connection yet
	 */
	ListenerLink(URI uri, String key, Supplier<UpdateMetadataCache.Notification> list,
			Predicate<UpdateMetadataCache.Notification> send) {
		this.uri = uri;
		this.key = key;
		this.list = list;
		this.send = send;
		this.thread = Thread.ofVirtual().name("EnerOS.Directory-ListenerLink").start(this::run);
	}

	/** Sends the current list as soon as possible. */
	void listChanged() {
		this.listChanged = true;
	}

	private void run() {
		WebSocket socket = null;
		try {
			while (!Thread.currentThread().isInterrupted()) {
				if (socket == null || socket.isInputClosed() || socket.isOutputClosed()) {
					if (socket != null) {
						socket.abort();
						this.log.info("The link to the Edge listener is closed");
					}
					socket = this.connect();
				}
				if (this.listChanged) {
					this.listChanged = false; // first, so that a change during the call is not lost
					if (this.send.test(this.list.get())) {
						this.log.info("Sent the list of Edges to the Edge listener");
					} else {
						this.listChanged = true;
					}
				}
				Thread.sleep(1_000);
			}
		} catch (InterruptedException e) {
			// closed
		} finally {
			if (socket != null) {
				socket.abort();
			}
		}
	}

	private WebSocket connect() throws InterruptedException {
		try {
			final var socket = this.client.newWebSocketBuilder() //
					.header("apikey", this.key) //
					.connectTimeout(CONNECT_TIMEOUT) //
					.buildAsync(this.uri, new WebSocket.Listener() {
						// Reads and ignores everything
					}) //
					.get(2 * CONNECT_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
			this.log.info("The link to the Edge listener is open");
			return socket;
		} catch (InterruptedException e) {
			throw e;
		} catch (Exception e) {
			this.log.debug("The Edge listener does not answer: {}", e.toString());
			return null;
		}
	}

	@Override
	public void close() {
		this.thread.interrupt();
		this.client.shutdownNow();
	}
}
