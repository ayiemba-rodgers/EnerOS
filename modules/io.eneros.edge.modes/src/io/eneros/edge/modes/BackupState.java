package io.eneros.edge.modes;

import io.openems.common.types.OptionsEnum;

/** What backup coordination does now. */
enum BackupState implements OptionsEnum {
	UNDEFINED(-1, "Undefined"), //
	NO_OUTAGE(0, "No outage"), //
	GENERATOR_OFF(1, "Outage, generator off"), //
	STARTING(2, "Outage, generator starts"), //
	GENERATOR_ON(3, "Outage, generator runs"), //
	WAITING(4, "Outage, waits for the next start"), //
	FAILED(5, "Outage, generator failed");

	private final int value;
	private final String name;

	private BackupState(int value, String name) {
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
