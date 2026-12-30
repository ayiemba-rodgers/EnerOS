package io.eneros.edge.modes;

import java.util.function.Consumer;

import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.value.Value;

/**
 * Tells whether a device has sent a new value of a Channel, also if the value is
 * the same as before.
 */
final class Arrivals {

	private Channel<Integer> channel;
	private Consumer<Value<Integer>> onNext;
	private Consumer<Value<Integer>> onSwitch;
	private volatile boolean isWaiting;
	private volatile boolean hasArrived;

	/** Watches this Channel from now on. A device that starts again has new Channels. */
	void watch(Channel<Integer> channel) {
		if (this.channel == channel) {
			return;
		}
		this.close();
		this.channel = channel;
		// A new value counts from the cycle in which the Controllers can read it
		this.onNext = channel.onSetNextValue(_ -> this.isWaiting = true);
		this.onSwitch = channel.onUpdate(_ -> {
			if (this.isWaiting) {
				this.isWaiting = false;
				this.hasArrived = true;
			}
		});
	}

	boolean hasArrived() {
		return this.hasArrived;
	}

	/** Waits for the next value. */
	void reset() {
		this.hasArrived = false;
	}

	void close() {
		if (this.channel != null) {
			this.channel.removeOnSetNextValueCallback(this.onNext);
			this.channel.removeOnUpdateCallback(this.onSwitch);
		}
		this.channel = null;
		this.isWaiting = false;
		this.hasArrived = false;
	}
}
