package io.eneros.edge.access;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.osgi.service.event.Event;

import io.openems.common.jsonrpc.base.JsonrpcNotification;
import io.openems.common.types.EdgeConfig;
import io.openems.edge.common.event.EdgeEventConstants;

class ConfigSenderTest {

	private static final class Tab implements Sessions.Connection {
		private final List<String> received = new ArrayList<>();
		private boolean isOpen = true;

		@Override
		public boolean isOpen() {
			return this.isOpen;
		}

		@Override
		public void close() {
			this.isOpen = false;
		}

		@Override
		public void send(JsonrpcNotification message) {
			this.received.add(message.getMethod());
		}
	}

	private long now;
	private final Sessions sessions = new Sessions(() -> this.now);
	private final ConfigSender sut = new ConfigSender(this.sessions);
	private final Tab one = new Tab();
	private final Tab two = new Tab();

	private void changeConfig() {
		this.sut.handleEvent(new Event(ConfigSender.TOPIC,
				Map.of(EdgeEventConstants.TOPIC_CONFIG_UPDATE_KEY, EdgeConfig.empty())));
	}

	@Test
	void everyLoggedInConnectionReceivesAChangeOnce() {
		final var token = this.sessions.start(this.one, "guest");
		this.sessions.resume(this.two, token);
		this.changeConfig();
		assertEquals(List.of("edgeRpc"), this.one.received);
		assertEquals(List.of("edgeRpc"), this.two.received);
	}

	@Test
	void nothingIsSentAfterTheLogout() {
		this.sessions.start(this.one, "guest");
		this.sessions.start(this.two, "guest");
		this.sessions.end(this.one);
		this.changeConfig();
		assertEquals(List.of(), this.one.received);
		assertEquals(1, this.two.received.size());
	}

	@Test
	void nothingIsSentAfterTwelveHours() {
		this.sessions.start(this.one, "guest");
		this.now += Duration.ofHours(12).toNanos();
		this.changeConfig();
		assertEquals(List.of(), this.one.received);
	}

	@Test
	void openEmsKeepsItsOtherEvents() {
		assertArrayEquals(new String[] { "a", "b" },
				Activator.withoutConfig(new String[] { "a", ConfigSender.TOPIC, "b" }));
	}
}
