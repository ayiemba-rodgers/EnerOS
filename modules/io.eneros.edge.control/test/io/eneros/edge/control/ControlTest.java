package io.eneros.edge.control;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.eneros.edge.control.api.Decision;
import io.eneros.edge.control.api.EnerosController;
import io.eneros.edge.control.api.Mode;
import io.eneros.edge.control.api.ModeState;
import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.SetpointRequests;
import io.eneros.edge.limits.api.LimitState;
import io.openems.common.channel.AccessMode;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.WriteChannel;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.test.DummyComponentManager;
import io.openems.edge.scheduler.api.Scheduler;

/** Tests the module with a Channel that is written directly, and the base of the Controllers. */
class ControlTest {

	private static final class Device extends AbstractOpenemsComponent implements OpenemsComponent {
		private enum ChannelId implements io.openems.edge.common.channel.ChannelId {
			RELAY(Doc.of(OpenemsType.BOOLEAN).accessMode(AccessMode.READ_WRITE)),
			LIMIT(Doc.of(OpenemsType.INTEGER).accessMode(AccessMode.READ_WRITE)),
			READ_ONLY(Doc.of(OpenemsType.BOOLEAN));

			private final Doc doc;

			private ChannelId(Doc doc) {
				this.doc = doc;
			}

			@Override
			public Doc doc() {
				return this.doc;
			}
		}

		private Device() {
			super(OpenemsComponent.ChannelId.values(), ChannelId.values());
			super.activate(null, "io0", "", true);
		}
	}

	private static final class FixedOrder extends AbstractOpenemsComponent implements Scheduler, OpenemsComponent {
		private final LinkedHashSet<String> controllers = new LinkedHashSet<>(List.of("a", "b"));

		private FixedOrder() {
			super(OpenemsComponent.ChannelId.values(), Scheduler.ChannelId.values());
			super.activate(null, "scheduler0", "", true);
		}

		@Override
		public String serviceFactoryPid() {
			return Order.FIXED_ORDER;
		}

		@Override
		public LinkedHashSet<String> getControllers() {
			return this.controllers;
		}
	}

	private final class Fake extends EnerosController {
		private Object value;
		private String target = "io0/Relay";

		private Fake(String id, Object value) {
			this.value = value;
			this.activate(null, id, "", true, Mode.AUTOMATIC);
		}

		private void mode(Mode mode) {
			this.modified(null, this.id(), "", true, mode);
		}

		@Override
		protected SetpointRequests setpointRequests() {
			return ControlTest.this.sut;
		}

		@Override
		protected Decision automatic() throws OpenemsNamedException {
			if (this.value == null) {
				throw new OpenemsException("no value");
			}
			return Decision.of(new Request.ChannelValue(this.target, this.value), "because");
		}

		@Override
		protected Decision manual() {
			return Decision.of(new Request.ChannelValue(this.target, false), "fixed");
		}
	}

	private long now = TimeUnit.HOURS.toNanos(1);
	private final Control sut = new Control(() -> this.now);
	private final Device device = new Device();
	private final FixedOrder scheduler = new FixedOrder();
	private final Fake a = new Fake("a", true);
	private final Fake b = new Fake("b", false);
	private final List<Object> driver = new ArrayList<>();

	@BeforeEach
	void before() {
		this.sut.componentManager = new DummyComponentManager().addComponent(this.device)
				.addComponent(this.scheduler).addComponent(this.a).addComponent(this.b);
		this.relay().onSetNextWrite(this.driver::add);
	}

	private WriteChannel<?> relay() {
		return (WriteChannel<?>) this.device._channel("Relay");
	}

	private void cycle(Runnable... controllers) {
		this.sut.beforeControllers();
		for (var controller : controllers) {
			controller.run();
		}
		this.sut.afterControllers();
		this.relay().getNextWriteValueAndReset();
		this.sut.afterWrite();
	}

	private static Runnable run(EnerosController controller) {
		return () -> {
			try {
				controller.run();
			} catch (OpenemsNamedException e) {
				// OpenEMS logs it and runs the next Controller
			}
		};
	}

	private Runnable write(boolean value) {
		return () -> assertDoesNotThrow(() -> this.relay().setNextWriteValueFromObject(value));
	}

	private static Object value(OpenemsComponent component, String channel) {
		return component._channel(channel).getNextValue().get();
	}

	private void assertEffective(String expected) {
		assertEquals(expected, value(this.sut, "EffectiveSetpoints"));
	}

	@Test
	void theFirstRequestIsWrittenOnce() {
		this.cycle(run(this.a), run(this.b));
		assertEquals(List.of(true), this.driver);
		assertEffective("io0/Relay=true (a)");
		assertEquals("b io0/Relay=false (a)", value(this.sut, "Conflicts"));
		assertEquals(1, value(this.sut, "OverriddenRequests"));
		assertEquals(true, value(this.a, "Active"));
		assertEquals("io0/Relay=true", value(this.a, "Request"));
		assertEquals("because", value(this.a, "Reason"));
		assertEquals("", value(this.a, "OverriddenBy"));
		assertEquals(false, value(this.b, "Active"));
		assertEquals("a", value(this.b, "OverriddenBy"));
		assertEquals(false, value(this.sut, "WrittenByOther"));
	}

	@Test
	void theSameValueIsNoConflict() {
		this.b.value = true;
		this.cycle(run(this.a), run(this.b));
		assertEquals("", value(this.sut, "Conflicts"));
		assertEquals(false, value(this.b, "Active"));
	}

	@Test
	void modes() {
		this.a.mode(Mode.MANUAL);
		this.b.value = true;
		this.cycle(run(this.a), run(this.b));
		assertEffective("io0/Relay=false (a)");
		assertEquals(ModeState.MANUAL.getValue(), value(this.a, "Mode"));

		this.a.mode(Mode.OFF);
		this.cycle(run(this.a), run(this.b));
		assertEffective("io0/Relay=true (b)");
		assertEquals(false, value(this.a, "Active"));
		assertEquals("", value(this.a, "Request"));
		assertEquals("The Controller is off", value(this.a, "Reason"));
	}

	@Test
	void aFailingControllerHasNoEffect() {
		this.cycle(run(this.a), run(this.b));
		this.a.value = null;
		this.cycle(run(this.a), run(this.b));
		assertEffective("io0/Relay=false (b)");
		assertEquals(false, value(this.a, "Active"));
		assertEquals("", value(this.a, "Request"));
		assertEquals("The Controller fails: no value", value(this.a, "Reason"));
	}

	@Test
	void aControllerThatDoesNotRunIsNotActive() {
		this.cycle(run(this.a));
		assertEquals(1, value(this.a, "Priority"));
		assertEquals(true, value(this.a, "Active"));
		this.scheduler.controllers.remove("a");
		this.cycle(run(this.b));
		assertEquals(false, value(this.a, "Active"));
		assertEquals(0, value(this.a, "Priority"));
		assertEquals("", value(this.a, "Request"));
	}

	@Test
	void anotherWriterAfterTheRequest() {
		this.cycle(run(this.a), this.write(false));
		assertEquals(List.of(true, false, true), this.driver);
		assertEffective("io0/Relay=true (a)");
		assertEquals(true, value(this.sut, "WrittenByOther"));

		this.now += TimeUnit.SECONDS.toNanos(50);
		this.cycle(run(this.a));
		assertEquals(true, value(this.sut, "WrittenByOther"));
		this.now += TimeUnit.SECONDS.toNanos(20);
		this.cycle(run(this.a));
		assertEquals(false, value(this.sut, "WrittenByOther"));
	}

	@Test
	void anotherWriterBeforeTheRequest() {
		this.cycle(this.write(true), run(this.b));
		assertEffective("io0/Relay=true (no Controller)");
		assertEquals(Entry.OTHER, value(this.b, "OverriddenBy"));
		assertEquals(true, value(this.sut, "WrittenByOther"));
	}

	/** As the guard of the hardware limits does it. */
	@Test
	void aLimitedValueIsShown() {
		final var limit = (WriteChannel<?>) this.device._channel("Limit");
		limit.onSetNextWrite(v -> {
			if (v instanceof Integer i && i > 8000) {
				limit.setNextWriteValueFromObject(8000);
			}
		});
		this.a.target = "io0/Limit";
		this.a.value = 9500;
		this.cycle(run(this.a));
		assertEffective("io0/Limit=8000 (a)");
		assertEquals(LimitState.LIMITED.getValue(), value(this.a, "LimitState"));
		assertEquals(false, value(this.sut, "WrittenByOther"));

		this.a.value = 7000;
		this.cycle(run(this.a));
		assertEquals(LimitState.NORMAL.getValue(), value(this.a, "LimitState"));
	}

	@Test
	void requestsThatCannotBeTaken() {
		final var request = List.<Request>of(new Request.ChannelValue("io0/Relay", true));
		assertThrows(OpenemsNamedException.class, () -> this.sut.submit(this.a, request));
		this.sut.beforeControllers();
		for (var wrong : List.of(new Request.ChannelValue("io0/ReadOnly", true),
				new Request.ChannelValue("io9/Relay", true), new Request.Power("io0", 1000, false),
				new Request.Power("ess9", 1000, false))) {
			assertThrows(OpenemsNamedException.class, () -> this.sut.submit(this.a, List.of(wrong)), wrong.toString());
		}
		assertThrows(IllegalArgumentException.class, () -> new Request.PowerRange("ess0", 1, 0));
	}

	@Test
	void aWrongOrderIsShownAfterSomeCycles() {
		this.scheduler.controllers.remove("a");
		for (var i = 1; i < Control.CYCLES_UNTIL_FAULT; i++) {
			this.cycle();
		}
		assertEquals(false, value(this.sut, "OrderNotValid"));
		this.cycle();
		assertEquals(true, value(this.sut, "OrderNotValid"));
		this.scheduler.controllers.add("a");
		this.cycle();
		assertEquals(false, value(this.sut, "OrderNotValid"));
	}
}
