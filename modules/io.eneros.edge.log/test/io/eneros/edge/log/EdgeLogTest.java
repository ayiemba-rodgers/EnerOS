package io.eneros.edge.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.helpers.MessageFormatter;

import io.eneros.edge.quality.api.ChannelQuality;
import io.eneros.edge.quality.api.Quality;
import io.openems.common.types.ChannelAddress;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.IntegerWriteChannel;
import io.openems.edge.common.channel.StateChannel;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.test.DummyManagedSymmetricEss;
import io.openems.edge.meter.test.DummyElectricityMeter;

class EdgeLogTest {

	private final List<String> entries = new ArrayList<>();
	private long now;
	private final EdgeLog sut = new EdgeLog(this.recorder(), () -> this.now);

	private Logger recorder() {
		return (Logger) Proxy.newProxyInstance(EdgeLogTest.class.getClassLoader(), new Class<?>[] { Logger.class },
				(_, method, args) -> {
					final var values = args.length == 2 && args[1] instanceof Object[] all ? all
							: Arrays.copyOfRange(args, 1, args.length);
					this.entries.add(method.getName() + " "
							+ MessageFormatter.arrayFormat((String) args[0], values).getMessage());
					return null;
				});
	}

	/** Returns the entries since the last call. */
	private List<String> entries() {
		final var result = List.copyOf(this.entries);
		this.entries.clear();
		return result;
	}

	private static final class DummyQuality implements ChannelQuality {
		private boolean isReachable = true;
		private final Map<String, Quality> states = new HashMap<>();

		@Override
		public Optional<Quality> of(ChannelAddress channel) {
			return Optional.ofNullable(this.states.get(channel.getChannelId()));
		}

		@Override
		public Optional<Boolean> isReachable(String componentId) {
			return Optional.of(this.isReachable);
		}
	}

	@Test
	void aDeviceThatStopsAndReturnsIsLogged() {
		final var components = List.<OpenemsComponent>of(new DummyElectricityMeter("meter0"));
		final var quality = new DummyQuality();
		quality.states.putAll(Map.of("ActivePower", Quality.VALID, "Voltage", Quality.VALID));
		this.sut.components(components, quality);
		this.sut.components(components, quality);
		assertEquals(List.of(), this.entries());

		quality.isReachable = false;
		quality.states.put("Voltage", Quality.STALE);
		this.sut.components(components, quality);
		this.sut.components(components, quality);
		assertEquals(List.of("warn [meter0] The device cannot be reached",
				"info [meter0] The quality changed from VALID to STALE for 1 of 2 Channels: [Voltage]"), this.entries());

		quality.isReachable = true;
		quality.states.putAll(Map.of("ActivePower", Quality.STALE, "Voltage", Quality.VALID));
		this.sut.components(components, quality);
		assertEquals(List.of("info [meter0] The device can be reached again",
				"info [meter0] The quality changed from STALE to VALID for 1 of 2 Channels: [Voltage]",
				"info [meter0] The quality changed from VALID to STALE for 1 of 2 Channels: [ActivePower]"),
				this.entries());
	}

	@Test
	void aFailingControllerIsLoggedOnceAndShown() {
		final var fails = Map.of("ctrl0", "No value");
		for (var i = 0; i < 10; i++) {
			this.sut.controllersFail(fails);
		}
		assertEquals(List.of("warn [ctrl0] The Controller fails: No value"), this.entries());
		assertEquals(true, this.sut.channel(EdgeLog.ChannelId.CONTROLLER_FAILS).getNextValue().get());
		assertEquals(1, this.sut.channel(EdgeLog.ChannelId.FAILING_CONTROLLERS).getNextValue().get());
		assertEquals("Failing:ctrl0", this.sut.debugLog());
		for (var i = 0; i < 4; i++) {
			this.sut.controllersFail(Map.of());
		}
		assertEquals(List.of(), this.entries());
		this.sut.controllersFail(Map.of());
		assertEquals(List.of("info [ctrl0] The Controller does not fail any more"), this.entries());
		assertEquals(false, this.sut.channel(EdgeLog.ChannelId.CONTROLLER_FAILS).getNextValue().get());
	}

	/** The words of OpenEMS 2026.12.0. Check them again for each new release. */
	@Test
	void theFailureOfAControllerIsRecognised() {
		assertEquals(Optional.of(Map.entry("ctrl0", "Value is invalid.")),
				LogFiles.failureOf("Error in Cycle-Step [Controller [ctrl0]]: Value is invalid."));
		assertEquals(Optional.of(Map.entry("ctrl0", "null")),
				LogFiles.failureOf("Error in Cycle-Step [Controller [ctrl0]]: null"));
		assertEquals(Optional.empty(), LogFiles.failureOf("Error in Cycle-Step [ProcessImage]: null"));
	}

	@Test
	void aWarningIsLoggedWhenItComesAndEnds() {
		final var id = EdgeLog.ChannelId.NOT_WRITTEN;
		final var state = (StateChannel) id.doc().<Channel<?>>createChannelInstance(new DummyElectricityMeter("x0"), id);
		final var component = new EdgeLogTestComponent("x0", state);
		this.sut.components(List.of(component), null);
		state.setNextValue(true);
		state.nextProcessImage();
		this.sut.components(List.of(component), null);
		this.sut.components(List.of(component), null);
		state.setNextValue(false);
		state.nextProcessImage();
		this.sut.components(List.of(component), null);
		assertEquals(List.of("warn [x0] WARNING x0/NotWritten: The log files are not written",
				"info [x0] WARNING x0/NotWritten has ended"), this.entries());
	}

	@Test
	void onlySetpointsOnTheirWayToADeviceAreLogged() throws Exception {
		final var ess = new DummyManagedSymmetricEss("ess0");
		final var channel = ess.<IntegerWriteChannel>channel(
				ManagedSymmetricEss.ChannelId.SET_REACTIVE_POWER_EQUALS);
		channel.getOnSetNextWrites().clear();
		this.sut.components(List.of(ess), null);
		channel.setNextWriteValue(100);
		this.sut.components(List.of(ess), null);
		assertEquals(List.of(), this.entries());

		channel.onSetNextWrite(_ -> {
		}); // the driver
		this.sut.components(List.of(ess), null);
		channel.setNextWriteValue(200);
		this.sut.components(List.of(ess), null);
		assertEquals(List.of("info [ess0] ess0/SetReactivePowerEquals is set to 200"), this.entries());

		// The Component is gone, so the Channel is left alone
		assertEquals(2, channel.getOnSetNextWrites().size());
		this.sut.components(List.of(), null);
		assertEquals(1, channel.getOnSetNextWrites().size());
	}
}
