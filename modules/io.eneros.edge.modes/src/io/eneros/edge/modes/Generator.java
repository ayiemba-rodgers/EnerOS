package io.eneros.edge.modes;

/** Decides when the generator runs during an outage. It holds no Channel, only what it was told. */
final class Generator {

	/** A single wrong reading does not count as a stop. */
	static final int SECONDS_UNTIL_STOPPED = 3;

	/**
	 * What is known in a control cycle.
	 *
	 * @param isOutage      true during an outage
	 * @param isUtilityBack true if the utility grid has voltage, and only the transfer
	 *                      switch still waits
	 * @param soc           the state of charge in %, or null if it is not valid
	 * @param isRunning     true if the generator has voltage, or null if it is not known
	 * @param isRelayOn     the start relay as it is read, or null if it is not known
	 */
	record Seen(boolean isOutage, boolean isUtilityBack, Integer soc, Boolean isRunning, Boolean isRelayOn) {
	}

	private BackupState state = BackupState.UNDEFINED;
	private String failure = "";
	private long since;
	private long lastSoc;
	private long lastRunning;
	private int attempts;

	BackupState state() {
		return this.state;
	}

	/** Gets why the generator is not started again. */
	String failure() {
		return this.failure;
	}

	/** Tells whether the start relay must be on. */
	boolean isWanted() {
		return this.state == BackupState.STARTING || this.state == BackupState.GENERATOR_ON;
	}

	/** Starts again from the relay, also after a failure. */
	void reset() {
		this.enter(BackupState.UNDEFINED, 0);
		this.attempts = 0;
	}

	void update(Seen seen, long now, BackupConfig config) {
		if (this.state == BackupState.UNDEFINED) {
			this.lastSoc = now;
		}
		if (seen.soc() != null) {
			this.lastSoc = now;
		}
		if (!seen.isOutage()) {
			this.attempts = 0;
			this.enter(BackupState.NO_OUTAGE, now);
			return;
		}
		if (config.startChannel().isBlank()) {
			this.follow(seen, now);
			return;
		}
		switch (this.state) {
		case UNDEFINED -> {
			// Edge can have started again while the generator runs
			if (Boolean.TRUE.equals(seen.isRelayOn())) {
				this.attempts = 1;
				this.run(Boolean.TRUE.equals(seen.isRunning()) ? BackupState.GENERATOR_ON : BackupState.STARTING, now);
			} else {
				this.enter(BackupState.GENERATOR_OFF, now);
			}
		}
		case NO_OUTAGE -> this.enter(BackupState.GENERATOR_OFF, now);
		case GENERATOR_OFF -> {
			if (!seen.isUtilityBack() && this.isNeeded(seen, now, config)) {
				this.attempts++;
				this.enter(BackupState.STARTING, now);
			}
		}
		case STARTING -> {
			if (Boolean.TRUE.equals(seen.isRunning())) {
				this.run(BackupState.GENERATOR_ON, now);
			} else if (now - this.since >= config.startTimeout()) {
				if (this.attempts >= config.startAttempts()) {
					this.fail("The generator did not start", now);
				} else {
					this.enter(BackupState.WAITING, now);
				}
			}
		}
		case GENERATOR_ON -> {
			if (!Boolean.FALSE.equals(seen.isRunning())) {
				this.lastRunning = now;
			}
			if (now - this.lastRunning >= SECONDS_UNTIL_STOPPED) {
				this.fail("The generator stopped by itself", now);
			} else if (config.startCondition() == StartCondition.STATE_OF_CHARGE && seen.soc() != null
					&& seen.soc() >= config.stopSoc()) {
				this.attempts = 0;
				this.enter(BackupState.GENERATOR_OFF, now);
			}
		}
		case WAITING -> {
			if (now - this.since >= config.startPause()) {
				this.enter(BackupState.GENERATOR_OFF, now);
			}
		}
		case FAILED -> {
			// until the outage ends or the mode is set again
		}
		}
	}

	/** The transfer switch starts the generator itself. */
	private void follow(Seen seen, long now) {
		if (seen.isRunning() != null) {
			this.enter(seen.isRunning() ? BackupState.GENERATOR_ON : BackupState.GENERATOR_OFF, now);
		} else if (this.state == BackupState.UNDEFINED || this.state == BackupState.NO_OUTAGE) {
			this.enter(BackupState.GENERATOR_OFF, now);
		}
	}

	private boolean isNeeded(Seen seen, long now, BackupConfig config) {
		if (config.startCondition() == StartCondition.OUTAGE) {
			return true;
		}
		// Without a valid value, the battery could run empty
		return seen.soc() == null ? now - this.lastSoc >= config.outageDelay() : seen.soc() <= config.startSoc();
	}

	private void run(BackupState state, long now) {
		this.lastRunning = now;
		this.enter(state, now);
	}

	private void fail(String failure, long now) {
		this.enter(BackupState.FAILED, now);
		this.failure = failure;
	}

	private void enter(BackupState state, long now) {
		if (this.state != state) {
			this.state = state;
			this.since = now;
			this.failure = "";
		}
	}
}
