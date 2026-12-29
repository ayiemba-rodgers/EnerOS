package io.eneros.edge.limits;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.function.ThrowingConsumer;
import io.openems.edge.common.channel.WriteChannel;

/**
 * Stands between a Channel and the driver of its device. It takes the callbacks of
 * the driver out of the Channel and calls them only with an allowed value. A guard
 * that only replaces a value afterwards is not enough: the driver would hold the
 * first value for a moment, and another thread could send it.
 */
final class Guard<T> implements ThrowingConsumer<T, OpenemsNamedException> {

	final WriteChannel<T> channel;
	/** Returns the value to write, or null to write nothing. */
	private final UnaryOperator<Object> rule;
	private final List<ThrowingConsumer<T, OpenemsNamedException>> driver = new CopyOnWriteArrayList<>();
	private final ThreadLocal<Boolean> isReplacing = ThreadLocal.withInitial(() -> false);
	private volatile boolean isWritten;

	Guard(WriteChannel<T> channel, UnaryOperator<Object> rule) {
		this.channel = channel;
		this.rule = rule;
		this.takeOver();
	}

	/** A driver can add a callback later. */
	void takeOver() {
		final var callbacks = this.channel.getOnSetNextWrites();
		if (!callbacks.contains(this)) {
			callbacks.add(0, this);
		}
		for (var callback : List.copyOf(callbacks)) {
			if (callback != this) {
				this.driver.add(callback);
				callbacks.remove(callback);
			}
		}
	}

	/** Gives the Channel back to the driver. */
	void remove() {
		final var callbacks = this.channel.getOnSetNextWrites();
		callbacks.addAll(this.driver);
		callbacks.remove(this);
	}

	void startCycle() {
		this.isWritten = false;
	}

	/** Returns true if a value was set in this control cycle. */
	boolean isWritten() {
		return this.isWritten;
	}

	@Override
	public void accept(T value) throws OpenemsNamedException {
		if (value != null && !this.isReplacing.get()) {
			final var allowed = this.rule.apply(value);
			if (!Objects.equals(allowed, value)) {
				this.isReplacing.set(true);
				try {
					this.channel.setNextWriteValueFromObject(allowed);
				} finally {
					this.isReplacing.set(false);
				}
				this.isWritten = true;
				return;
			}
		}
		if (value != null) {
			this.isWritten = true;
		}
		OpenemsNamedException failure = null;
		for (var callback : this.driver) {
			try {
				callback.accept(value);
			} catch (OpenemsNamedException e) {
				failure = e;
			}
		}
		if (failure != null) {
			throw failure;
		}
	}
}
