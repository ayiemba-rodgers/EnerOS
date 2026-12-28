package io.eneros.edge.configstore;

import java.util.function.Predicate;

/**
 * Where a version comes from. See the Data and Telemetry Specification, section
 * 18.
 */
enum Origin {
	ON_SITE, REMOTE_UPDATE, RESTORED_SNAPSHOT, LOADED_TEMPLATE, AUTOMATIC, FOUND_AT_START;

	/** True while this thread handles a request that came from Backend. */
	static final ThreadLocal<Boolean> REMOTE = ThreadLocal.withInitial(() -> false);

	/** A request of the local UI or the REST interface. */
	private static final Predicate<String> REQUEST = n -> n.startsWith("io.openems.edge.common.jsonapi.");
	/** The OpenEMS admin console. */
	private static final Predicate<String> CONSOLE = n -> n.startsWith("org.apache.felix.webconsole.");

	/** Who makes a change. */
	record Source(Origin origin, boolean namesUser) {
	}

	/**
	 * Finds out who makes the change that this thread is storing. OpenEMS does not
	 * pass this on, so it is read from the calls that led here.
	 *
	 * @return the {@link Source}
	 */
	static Source ofThisThread() {
		if (isCalledFrom(REQUEST)) {
			return new Source(ON_SITE, true);
		}
		return new Source(isCalledFrom(CONSOLE) ? ON_SITE : AUTOMATIC, false);
	}

	private static boolean isCalledFrom(Predicate<String> className) {
		return StackWalker.getInstance()
				.walk(calls -> calls.map(StackWalker.StackFrame::getClassName).anyMatch(className));
	}
}
