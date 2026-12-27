package io.eneros.backend.edgegate;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stands between the TLS proxy and the OpenEMS Edge listener. Checks the
 * identity key of each new connection, replaces it with an internal key, and
 * passes everything after the header on unchanged.
 */
final class Gate implements AutoCloseable {

	/** The most connections that have not shown a valid key yet. */
	private static final int MAX_UNCHECKED = 200;
	private static final Duration HEADER_TIMEOUT = Duration.ofSeconds(10);
	private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

	/** Compared by identity: an Edge can have more than one connection. */
	private static final class Connection {
		private final String edgeId;
		private final Socket edge;
		private final Socket listener;

		private Connection(String edgeId, Socket edge, Socket listener) {
			this.edgeId = edgeId;
			this.edge = edge;
			this.listener = listener;
		}

		/** Both sides, so that a listener that does not respond holds nothing open. */
		private void close() {
			Gate.close(this.edge);
			Gate.close(this.listener);
		}
	}

	private final Logger log = LoggerFactory.getLogger(Gate.class);
	private final Set<Connection> connections = ConcurrentHashMap.newKeySet();
	private final Semaphore unchecked = new Semaphore(MAX_UNCHECKED);
	private final URI listener;
	private final Function<String, Optional<String>> edgeIdForKey;
	private final Function<String, Optional<String>> listenerKey;
	private final ServerSocket server;
	private final Observer observer;

	/** Is told about each connection. */
	interface Observer {
		/**
		 * Is told about a connection.
		 *
		 * @param edgeId the Edge-ID, or null if the key is not valid
		 * @param what   what happened
		 */
		void onConnection(String edgeId, What what);
	}

	enum What {
		CONNECT, DISCONNECT, REFUSE
	}

	/**
	 * Opens the port. Connections wait until {@link #start()}.
	 *
	 * @param port         the port, on this host only
	 * @param listener     the address of the Edge listener
	 * @param edgeIdForKey gets the Edge-ID for a valid identity key
	 * @param listenerKey  gets the internal key for an Edge-ID
	 * @param observer     is told about each connection
	 * @throws IOException if the port cannot be opened
	 */
	Gate(int port, URI listener, Function<String, Optional<String>> edgeIdForKey,
			Function<String, Optional<String>> listenerKey, Observer observer) throws IOException {
		if (!"ws".equals(listener.getScheme()) || listener.getHost() == null || listener.getPort() < 0) {
			throw new IllegalArgumentException("The address of the Edge listener must be ws://<host>:<port>");
		}
		this.listener = listener;
		this.edgeIdForKey = edgeIdForKey;
		this.listenerKey = listenerKey;
		this.observer = observer;
		this.server = new ServerSocket();
		try {
			this.server.setReuseAddress(true);
			this.server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), MAX_UNCHECKED);
		} catch (IOException e) {
			close(this.server);
			throw e;
		}
	}

	void start() {
		Thread.ofVirtual().name("EnerOS.EdgeGate").start(this::accept);
	}

	int port() {
		return this.server.getLocalPort();
	}

	/** Closes every connection of an Edge. Call it after the directory has changed. */
	void disconnect(String edgeId) {
		var count = 0;
		for (var c : this.connections) {
			if (c.edgeId.equals(edgeId)) {
				c.close();
				count++;
			}
		}
		this.log.info("The key of [{}] has changed. Closed {} connection(s)", edgeId, count);
	}

	private void accept() {
		while (!this.server.isClosed()) {
			try {
				final var socket = this.server.accept();
				if (this.unchecked.tryAcquire()) {
					Thread.ofVirtual().name("EnerOS.EdgeGate-Edge").start(() -> this.handle(socket));
				} else {
					close(socket);
				}
			} catch (IOException e) {
				if (!this.server.isClosed()) {
					this.log.error("Cannot accept a connection: {}", e.getMessage());
					pause();
				}
			}
		}
	}

	private void handle(Socket edge) {
		try (edge; var upstream = new Socket(Proxy.NO_PROXY)) {
			final Header header;
			final Connection connection;
			try {
				header = Header.read(edge, HEADER_TIMEOUT);
				connection = this.check(header, edge, upstream);
			} finally {
				this.unchecked.release();
			}
			if (connection == null) {
				this.log.warn("Refused an Edge connection without a valid key");
				answer(edge, "401 Unauthorized");
				this.observer.onConnection(null, What.REFUSE);
				return;
			}
			try {
				this.pass(header, connection);
			} finally {
				this.connections.remove(connection);
			}
		} catch (IOException e) {
			this.log.debug("Connection ended: {}", e.getMessage());
		}
	}

	/** Adds the connection if its key is valid; otherwise returns null. */
	private Connection check(Header header, Socket edge, Socket upstream) {
		final var key = header.key();
		final var edgeId = key.flatMap(this.edgeIdForKey);
		if (edgeId.isEmpty()) {
			return null;
		}
		final var connection = new Connection(edgeId.get(), edge, upstream);
		this.connections.add(connection);
		// Check again after adding: a change in between is seen either here or by the one who closes
		if (this.server.isClosed() || !edgeId.equals(key.flatMap(this.edgeIdForKey))) {
			this.connections.remove(connection);
			return null;
		}
		return connection;
	}

	private void pass(Header header, Connection c) throws IOException {
		final var key = this.listenerKey.apply(c.edgeId)
				.orElseThrow(() -> new IOException("[" + c.edgeId + "] is not registered"));
		try {
			// Looks the host up each time, because its address can change
			c.listener.connect(new InetSocketAddress(this.listener.getHost(), this.listener.getPort()),
					(int) CONNECT_TIMEOUT.toMillis());
		} catch (IOException e) {
			if (!c.edge.isClosed()) {
				this.log.warn("[{}] cannot connect, because the Edge listener does not answer", c.edgeId);
				answer(c.edge, "503 Service Unavailable");
			}
			return;
		}
		c.edge.setTcpNoDelay(true);
		c.listener.setTcpNoDelay(true);
		c.listener.getOutputStream().write(header.withKey(key));
		this.log.info("[{}] is connected", c.edgeId);
		this.observer.onConnection(c.edgeId, What.CONNECT);
		final var back = Thread.ofVirtual().name("EnerOS.EdgeGate-Listener")
				.start(() -> copy(c, c.listener, c.edge));
		copy(c, c.edge, c.listener);
		try {
			back.join();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		this.log.info("[{}] is disconnected", c.edgeId);
		this.observer.onConnection(c.edgeId, What.DISCONNECT);
	}

	/** Copies until one side is closed, then closes both. */
	private static void copy(Connection c, Socket from, Socket to) {
		try {
			from.getInputStream().transferTo(to.getOutputStream());
		} catch (IOException e) {
			// one side is closed
		} finally {
			c.close();
		}
	}

	private static void answer(Socket edge, String status) throws IOException {
		edge.getOutputStream().write(("HTTP/1.1 " + status + "\r\nConnection: close\r\nContent-Length: 0\r\n\r\n")
				.getBytes(ISO_8859_1));
	}

	private static void pause() {
		try {
			Thread.sleep(1_000);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void close(Closeable c) {
		try {
			c.close();
		} catch (IOException e) {
			// already closed
		}
	}

	/** Closes the port and all connections. */
	@Override
	public void close() {
		close(this.server);
		this.connections.forEach(Connection::close);
	}
}
