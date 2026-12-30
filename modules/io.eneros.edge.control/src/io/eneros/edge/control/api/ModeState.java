package io.eneros.edge.control.api;

import io.openems.common.types.OptionsEnum;

/** The {@link Mode} of an EnerOS Controller, as shown in its Channel. */
public enum ModeState implements OptionsEnum {
	UNDEFINED(-1, "Undefined"), //
	AUTOMATIC(0, "Automatic"), //
	MANUAL(1, "Manual"), //
	OFF(2, "Off");

	private final int value;
	private final String name;

	private ModeState(int value, String name) {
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
}
