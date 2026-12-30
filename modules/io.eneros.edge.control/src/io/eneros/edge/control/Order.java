package io.eneros.edge.control;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The order in which the Controllers run.
 *
 * @param ids    the Controllers, highest first
 * @param faults what is wrong with the order
 */
record Order(List<String> ids, List<String> faults) {

	static final String FIXED_ORDER = "Scheduler.FixedOrder";

	/** A Scheduler and the Controllers that it runs. */
	record Schedule(String id, String type, Collection<String> controllers) {
	}

	/**
	 * Checks that one Scheduler runs every Controller in an order that is set.
	 *
	 * @param schedules   the enabled Schedulers, sorted by their ID, as OpenEMS runs them
	 * @param controllers the IDs of the enabled Controllers
	 * @return the order
	 */
	static Order of(List<Schedule> schedules, List<String> controllers) {
		final var ids = schedules.stream().flatMap(s -> s.controllers().stream()).distinct().toList();
		final var faults = new ArrayList<String>();
		if (schedules.size() != 1) {
			faults.add("There must be one Scheduler, not " + schedules.size());
		}
		schedules.stream().filter(s -> !FIXED_ORDER.equals(s.type()))
				.forEach(s -> faults.add(s.id() + " is not of the type " + FIXED_ORDER));
		controllers.stream().filter(c -> !ids.contains(c)).sorted()
				.forEach(c -> faults.add(c + " is not in the order and does not run"));
		return new Order(ids, List.copyOf(faults));
	}

	/** Gets the place of a Controller. 1 is the highest, 0 is not in the order. */
	int priorityOf(String id) {
		return this.ids.indexOf(id) + 1;
	}
}
