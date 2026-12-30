package io.eneros.edge.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.eneros.edge.control.Order.Schedule;

class OrderTest {

	private static Schedule fixed(String id, String... controllers) {
		return new Schedule(id, Order.FIXED_ORDER, List.of(controllers));
	}

	@Test
	void valid() {
		final var order = Order.of(List.of(fixed("scheduler0", "limit", "self")), List.of("self", "limit"));
		assertTrue(order.faults().isEmpty());
		assertEquals(1, order.priorityOf("limit"));
		assertEquals(2, order.priorityOf("self"));
		assertEquals(0, order.priorityOf("other"));
	}

	@Test
	void aControllerIsMissing() {
		assertEquals(List.of("self is not in the order and does not run"),
				Order.of(List.of(fixed("scheduler0", "limit")), List.of("self", "limit")).faults());
	}

	@Test
	void notOneScheduler() {
		assertEquals(List.of("There must be one Scheduler, not 0"), Order.of(List.of(), List.of()).faults());
		final var two = Order.of(List.of(fixed("scheduler0", "a"), fixed("scheduler1", "b", "a")), List.of("a", "b"));
		assertEquals(List.of("There must be one Scheduler, not 2"), two.faults());
		assertEquals(List.of("a", "b"), two.ids());
	}

	@Test
	void noFixedOrder() {
		assertEquals(List.of("scheduler0 is not of the type Scheduler.FixedOrder"),
				Order.of(List.of(new Schedule("scheduler0", "Scheduler.AllAlphabetically", List.of("a"))),
						List.of("a")).faults());
	}
}
