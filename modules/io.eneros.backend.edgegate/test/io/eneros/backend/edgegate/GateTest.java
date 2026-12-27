package io.eneros.backend.edgegate;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GateTest {

	/** What the gate has reported. */
	private final java.util.List<String> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
	private static final Duration LIMIT = Duration.ofSeconds(20);

	/** Identity key to Edge-ID. */
	private final Map<String, String> keys = new ConcurrentHashMap<>(Map.of("key-1", "edge1", "key-2", "edge2"));
	private ServerSocket listener;
	private Gate gate;

	@BeforeEach
	void setUp() throws Exception {
		this.listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		// Sends back the header, then everything it receives
		background(() -> {
			while (true) {
				final var s = this.listener.accept();
				background(() -> {
					try (s) {
						s.getInputStream().transferTo(s.getOutputStream());
					} catch (IOException e) {
						// closed
					}
					return null;
				});
			}
		});
		this.gate = this.gate(this.listener.getLocalPort());
		this.gate.start();
	}

	@AfterEach
	void tearDown() throws Exception {
		this.gate.close();
		this.listener.close();
	}

	private static void background(Callable<Void> task) {
		Thread.ofVirtual().start(() -> {
			try {
				task.call();
			} catch (Exception e) {
				// the test has ended
			}
		});
	}

	private Gate gate(int listenerPort) throws IOException {
		return new Gate(0, URI.create("ws://localhost:" + listenerPort), k -> Optional.ofNullable(this.keys.get(k)),
				edgeId -> Optional.of("internal-" + edgeId),
				(edgeId, what) -> this.seen.add(what + " " + edgeId));
	}

	private static Socket connect(Gate gate, String key) throws IOException {
		final var s = new Socket(InetAddress.getLoopbackAddress(), gate.port());
		s.getOutputStream().write(("GET / HTTP/1.1\r\napikey: " + key + "\r\n\r\n").getBytes(ISO_8859_1));
		return s;
	}

	private static String readHeader(Socket s) throws IOException {
		final var result = new StringBuilder();
		while (result.indexOf("\r\n\r\n") < 0) {
			final var b = s.getInputStream().read();
			if (b < 0) {
				break;
			}
			result.append((char) b);
		}
		return result.toString();
	}

	private static void assertClosed(Socket s) {
		assertTimeoutPreemptively(LIMIT, () -> {
			try {
				assertEquals(-1, s.getInputStream().read());
			} catch (IOException e) {
				// reset
			}
		});
	}

	private Socket open(String key) throws IOException {
		final var s = connect(this.gate, key);
		final var header = readHeader(s);
		assertEquals("GET / HTTP/1.1\r\napikey: internal-" + this.keys.get(key) + "\r\n\r\n", header);
		return s;
	}

	private static void assertWorks(Socket s) throws IOException {
		s.getOutputStream().write(7);
		assertEquals(7, s.getInputStream().read());
	}

	@Test
	void passesDataOnUnchangedWithoutTheIdentityKey() throws Exception {
		assertTimeoutPreemptively(LIMIT, () -> {
			try (var s = this.open("key-1")) {
				final var data = new byte[1_000_000];
				new Random(1).nextBytes(data);
				background(() -> {
					s.getOutputStream().write(data);
					return null;
				});
				assertArrayEquals(data, s.getInputStream().readNBytes(data.length));
			}
		});
	}

	@Test
	void refusesAnInvalidKey() throws Exception {
		for (var key : new String[] { "key-3", "", "internal-edge1", "edge1" }) {
			try (var s = connect(this.gate, key)) {
				assertTrue(readHeader(s).startsWith("HTTP/1.1 401 "), key);
				assertClosed(s);
			}
		}
	}

	@Test
	void reportsEachConnection() throws Exception {
		try (var s = this.open("key-1")) {
			assertWorks(s);
		}
		try (var s = connect(this.gate, "key-3")) {
			assertTrue(readHeader(s).startsWith("HTTP/1.1 401 "));
		}
		assertTimeoutPreemptively(LIMIT, () -> {
			while (this.seen.size() < 3) {
				Thread.sleep(5);
			}
		});
		assertEquals(java.util.Set.of("CONNECT edge1", "DISCONNECT edge1", "REFUSE null"),
				java.util.Set.copyOf(this.seen));
	}

	@Test
	void changedKeyClosesOnlyTheConnectionsOfThatEdge() throws Exception {
		try (var a = this.open("key-1"); var b = this.open("key-1"); var other = this.open("key-2")) {
			this.keys.remove("key-1");
			this.keys.put("key-1b", "edge1");
			this.gate.disconnect("edge1");
			assertClosed(a);
			assertClosed(b);
			assertWorks(other);
			try (var old = connect(this.gate, "key-1"); var replaced = this.open("key-1b")) {
				assertTrue(readHeader(old).startsWith("HTTP/1.1 401 "));
				assertWorks(replaced);
			}
		}
	}

	@Test
	void noConnectionSurvivesARevocationAtTheSameMoment() throws Exception {
		for (var i = 0; i < 100; i++) {
			this.keys.put("key-1", "edge1");
			final var sockets = new ArrayList<Socket>();
			for (var j = 0; j < 5; j++) {
				sockets.add(connect(this.gate, "key-1"));
			}
			this.keys.remove("key-1");
			this.gate.disconnect("edge1");
			for (var s : sockets) {
				assertTimeoutPreemptively(LIMIT, () -> {
					try (s) {
						s.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
					} catch (IOException e) {
						// reset
					}
				});
			}
		}
	}

	@Test
	void closesAConnectionWhileTheListenerDoesNotRespond() throws Exception {
		try (var silent = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
				var g = this.gate(silent.getLocalPort())) {
			g.start();
			try (var s = connect(g, "key-1"); var upstream = silent.accept()) {
				// More than the buffers hold, so that the gate waits for the listener
				background(() -> {
					s.getOutputStream().write(new byte[50_000_000]);
					return null;
				});
				Thread.sleep(300);
				g.disconnect("edge1");
				assertClosed(s);
			}
		}
	}

	@Test
	void answersWhenTheListenerIsNotAvailable() throws Exception {
		final int port;
		try (var closed = new ServerSocket(0)) {
			port = closed.getLocalPort();
		}
		try (var g = this.gate(port)) {
			g.start();
			try (var s = connect(g, "key-1")) {
				assertTrue(readHeader(s).startsWith("HTTP/1.1 503 "));
			}
		}
	}

	@Test
	void refusesATooLongHeader() throws Exception {
		try (var s = connect(this.gate, "k".repeat(9_000))) {
			assertClosed(s);
		}
	}

	@Test
	void slowHeaderIsCutOff() throws Exception {
		try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
				var client = new Socket(server.getInetAddress(), server.getLocalPort());
				var s = server.accept()) {
			background(() -> {
				while (true) {
					client.getOutputStream().write('a');
					Thread.sleep(50);
				}
			});
			assertTimeoutPreemptively(LIMIT,
					() -> assertThrows(IOException.class, () -> Header.read(s, Duration.ofMillis(400))));
		}
	}

	@Test
	void closingTheGateClosesEverything() throws Exception {
		try (var a = this.open("key-1"); var b = this.open("key-2")) {
			this.gate.close();
			assertClosed(a);
			assertClosed(b);
			assertThrows(IOException.class, () -> connect(this.gate, "key-1"));
		}
	}

	@Test
	void isReachableFromThisHostOnly() throws Exception {
		final var addresses = NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses)
				.filter(a -> !a.isLoopbackAddress() && !a.isLinkLocalAddress()).toList();
		for (var address : addresses) {
			assertThrows(IOException.class, () -> new Socket(address, this.gate.port()).close());
		}
	}

	@Test
	void listenerAddressMustBeComplete() {
		for (var uri : new String[] { "wss://localhost:8081", "ws://localhost", "localhost:8081" }) {
			assertThrows(IllegalArgumentException.class, () -> new Gate(0, URI.create(uri), null, null, null), uri);
		}
		assertFalse(this.gate.port() == 0);
	}
}
