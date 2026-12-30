package io.eneros.edge.modes;

/** When the generator starts during an outage. */
enum StartCondition {
	/** At a low state of charge. The battery supplies the load alone until then. */
	STATE_OF_CHARGE,
	/** At every outage, for a battery that cannot supply the load alone. */
	OUTAGE
}
