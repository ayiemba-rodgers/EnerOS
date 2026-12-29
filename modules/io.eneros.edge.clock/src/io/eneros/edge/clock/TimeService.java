package io.eneros.edge.clock;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

/** Asks the time service on this gateway for its state. This needs no administrator rights. */
@FunctionalInterface
interface TimeService {

	NtpAnswer ask() throws IOException;

	static TimeService onPort(int port) {
		return () -> {
			try (var socket = new DatagramSocket()) {
				socket.setSoTimeout(1000);
				socket.connect(InetAddress.ofLiteral("127.0.0.1"), port);
				final var id = ThreadLocalRandom.current().nextLong();
				final var request = NtpAnswer.request(id);
				final var sent = Instant.now();
				socket.send(new DatagramPacket(request, request.length));
				final var answer = new DatagramPacket(new byte[512], 512);
				socket.receive(answer);
				return NtpAnswer.read(answer.getData(), answer.getLength(), id, sent, Instant.now());
			}
		};
	}
}
