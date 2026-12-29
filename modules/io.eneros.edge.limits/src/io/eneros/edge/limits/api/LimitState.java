package io.eneros.edge.limits.api;

import io.openems.common.types.OptionsEnum;

/** What the hardware limits do with an asset. The last of several states counts. */
public enum LimitState implements OptionsEnum {
	UNDEFINED(-1, "Undefined"), //
	/** No setpoint was changed. */
	NORMAL(0, "Normal"), //
	/** The setpoint is at its limit. */
	LIMITED(1, "Limited"), //
	/** Nothing may be written, or a battery is held at 0 W. */
	BLOCKED(2, "Blocked"), //
	/** The asset has tripped and waits for its release. */
	TRIPPED(3, "Tripped");

	private final int value;
	private final String name;

	private LimitState(int value, String name) {
		this.value = value;
		this.name = name;
	}

	@Override
	public int getValue() {
		return this.value;
	}

	@Override
	public String getName() {
		return this.name;
	}

	@Override
	public OptionsEnum getUndefined() {
		return UNDEFINED;
	}

	/**
	 * Gets the more severe of two states.
	 *
	 * @param other the other state
	 * @return the more severe one
	 */
	public LimitState worse(LimitState other) {
		return this.compareTo(other) >= 0 ? this : other;
	}
}
