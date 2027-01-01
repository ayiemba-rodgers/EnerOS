package io.eneros.edge.control;

import io.eneros.edge.control.api.Request;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;

/**
 * A battery. OpenEMS keeps the first power that is set in a control cycle and drops
 * later ones without a message, so each request is compared with what is still
 * possible before it is passed on.
 */
final class BatteryTarget extends Target {

	/** OpenEMS takes a power as fixed if less than this is left between the limits. */
	private static final int FIXED = 10;

	/** The power that is still possible in this cycle, in W. */
	record Range(int min, int max) {
		boolean isFixed() {
			return (long) this.max - this.min < FIXED;
		}

		int fit(int watt) {
			return Math.max(this.min, Math.min(this.max, watt));
		}
	}

	/** The battery in OpenEMS. */
	interface Battery {
		Range possible() throws OpenemsNamedException;

		/** Returns true if the battery is held at 0 W and no Controller did that. */
		boolean isHeld() throws OpenemsNamedException;

		void set(int watt, boolean isClosedLoop) throws OpenemsNamedException;

		void limit(String by, int lower, int upper) throws OpenemsNamedException;

		/** Gets the power that OpenEMS calculated for this cycle, or null. */
		Integer setpoint();
	}

	private final Battery battery;
	/** What was possible after the last request, or null. */
	private Range last;

	BatteryTarget(Battery battery) {
		this.battery = battery;
	}

	@Override
	void startCycle() {
		super.startCycle();
		this.last = null;
	}

	@Override
	protected void decide(Entry entry) throws OpenemsNamedException {
		final var possible = this.battery.possible();
		if (this.owner == null && possible.isFixed() && !possible.equals(this.last) && !this.battery.isHeld()) {
			entry.overriddenBy = Entry.OTHER;
			return;
		}
		switch (entry.request) {
		case Request.Power power -> this.decide(entry, power, possible);
		case Request.PowerRange range -> this.decide(entry, range, possible);
		case Request.ChannelValue value -> throw new IllegalArgumentException(value + " is no request for a battery");
		}
	}

	private void decide(Entry entry, Request.Power request, Range possible) throws OpenemsNamedException {
		if (this.owner != null) {
			entry.overriddenBy = this.owner.by.id();
			return;
		}
		final var watt = possible.fit(request.watt());
		this.battery.set(watt, request.isClosedLoop());
		this.owner = entry;
		if (watt != request.watt()) {
			this.mark(entry, request.watt(), request.watt());
		}
	}

	private void decide(Entry entry, Request.PowerRange request, Range possible) throws OpenemsNamedException {
		if (this.owner != null) {
			final var watt = possible.fit(((Request.Power) this.owner.request).watt());
			if (watt < request.lower() || watt > request.upper()) {
				entry.overriddenBy = this.owner.by.id();
			}
			return;
		}
		if (request.lower() > possible.max() || request.upper() < possible.min()) {
			this.mark(entry, request.lower(), request.upper());
		}
		// Limits that contradict each other would make OpenEMS write 0 W to every battery
		final var lower = possible.fit(request.lower());
		final var upper = possible.fit(request.upper());
		if (entry.overriddenBy != null) {
			entry.fitted = new Request.PowerRange(request.target(), lower, upper);
		}
		this.battery.limit(entry.by.id(), lower, upper);
		this.last = this.battery.possible();
	}

	/** Finds what stands against a request: the range of another Controller, or the hardware. */
	private void mark(Entry entry, int lower, int upper) {
		for (var e : this.entries) {
			if (e.request instanceof Request.PowerRange
					&& (lower > e.range().upper() || upper < e.range().lower())) {
				entry.overriddenBy = e.by.id();
				return;
			}
		}
		entry.isLimited = true;
	}

	/**
	 * Without a request for one power, OpenEMS stays as near to 0 W as the ranges
	 * allow. For a battery cluster it finds no solution if 0 W is not allowed, and
	 * then writes 0 W to all batteries. So the power is set here.
	 */
	@Override
	void afterControllers() throws OpenemsNamedException {
		if (this.owner != null || this.entries.stream().noneMatch(e -> e.request instanceof Request.PowerRange)) {
			return;
		}
		final var possible = this.battery.possible();
		final var nearest = possible.fit(0);
		if (nearest != 0 && !possible.isFixed()) {
			this.battery.set(nearest, false);
		}
	}

	@Override
	Entry active() {
		if (this.owner != null) {
			return this.decidedBy(this.owner);
		}
		// Without a request for one power, OpenEMS stays as near to 0 W as the ranges allow
		final var setpoint = this.battery.setpoint();
		if (setpoint == null || setpoint == 0) {
			return null;
		}
		return this.entries.stream() //
				.filter(e -> e.request instanceof Request.PowerRange
						&& (setpoint > 0 ? e.range().lower() > 0 : e.range().upper() < 0)) //
				.max((a, b) -> Long.compare(need(a), need(b))).map(this::decidedBy).orElse(null);
	}

	/** Finds the Controller at the end: a range can be cut by another range above it. */
	private Entry decidedBy(Entry entry) {
		var result = entry;
		while (result != null && result.overriddenBy != null) {
			result = this.entryOf(result.overriddenBy);
		}
		return result;
	}

	/** How far a range moves the battery away from 0 W. */
	private static long need(Entry entry) {
		return Math.max(entry.range().lower(), -(long) entry.range().upper());
	}

	@Override
	Object effective() {
		return this.battery.setpoint();
	}
}
