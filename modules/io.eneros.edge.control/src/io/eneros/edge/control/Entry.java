package io.eneros.edge.control;

import io.eneros.edge.control.api.Request;
import io.eneros.edge.control.api.Requester;

/** One request in the running control cycle, and what became of it. */
final class Entry {

	/** Stands for a Controller of OpenEMS or an interface. OpenEMS does not tell which. */
	static final String OTHER = "not by an EnerOS Controller";

	final Requester by;
	final Request request;
	/** The ID of the Controller that overrode it, {@link #OTHER}, or null. */
	String overriddenBy;
	/** The hardware limits or the battery itself changed it. */
	boolean isLimited;

	Entry(Requester by, Request request) {
		this.by = by;
		this.request = request;
	}
}
