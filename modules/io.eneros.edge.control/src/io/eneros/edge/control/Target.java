package io.eneros.edge.control;

import java.util.ArrayList;
import java.util.List;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/** One controlled asset, with the requests for it in the running control cycle. */
abstract class Target {

	protected final List<Entry> entries = new ArrayList<>();
	/** Sets the value in this cycle. */
	protected Entry owner;

	void startCycle() {
		this.entries.clear();
		this.owner = null;
	}

	final void add(Entry entry) throws OpenemsNamedException {
		if (this.entries.stream().anyMatch(e -> e.by == entry.by)) {
			return; // a second Scheduler runs the same Controller again
		}
		this.decide(entry);
		this.entries.add(entry);
	}

	/** Passes the request on, or marks it as overridden. */
	protected abstract void decide(Entry entry) throws OpenemsNamedException;

	/** Runs after the last Controller. */
	void afterControllers() throws OpenemsNamedException {
	}

	/** Gets the entry whose request is the effective setpoint, or null. */
	abstract Entry active();

	/** Gets the setpoint that goes to the device, or null. */
	abstract Object effective();

	final List<Entry> entries() {
		return this.entries;
	}

	protected final Entry entryOf(String id) {
		return this.entries.stream().filter(e -> e.by.id().equals(id)).findFirst().orElse(null);
	}
}
