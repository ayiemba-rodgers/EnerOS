package io.eneros.edge.control.api;

/** The mode of an EnerOS Controller, as set in its settings. */
public enum Mode {
	/** The Controller calculates its requests. */
	AUTOMATIC(ModeState.AUTOMATIC),
	/** The Controller requests the fixed value of its settings. */
	MANUAL(ModeState.MANUAL),
	/** The Controller requests nothing. */
	OFF(ModeState.OFF);

	final ModeState state;

	private Mode(ModeState state) {
		this.state = state;
	}
}
