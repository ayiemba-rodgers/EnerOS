package io.eneros.edge.control;

import io.eneros.edge.control.api.Request;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.function.ThrowingConsumer;
import io.openems.edge.common.channel.WriteChannel;

/**
 * A Channel that is written directly, such as a relay. OpenEMS keeps the last value,
 * so only the first request is written, and it is written again if another part of
 * OpenEMS writes a different value after it.
 */
final class ChannelTarget extends Target {

	private final WriteChannel<?> channel;
	private final ThrowingConsumer<Object, OpenemsNamedException> listener = this::written;
	private boolean isWriting;
	/** Another part of OpenEMS wrote in this cycle. It can be another thread. */
	private volatile boolean isWrittenByOther;
	private Object effective;

	ChannelTarget(WriteChannel<?> channel) {
		this.channel = channel;
		this.isWrittenByOther = channel.getNextWriteValue().isPresent(); // before the first request
		listeners(channel).add(this.listener);
	}

	/** The listener takes values of every type. */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static java.util.List<ThrowingConsumer<Object, OpenemsNamedException>> listeners(WriteChannel channel) {
		return channel.getOnSetNextWrites();
	}

	/** The guard of the hardware limits can hold the listener. It then only gets values. */
	void close() {
		listeners(this.channel).remove(this.listener);
	}

	boolean isFor(WriteChannel<?> channel) {
		return this.channel == channel;
	}

	private void written(Object value) {
		if (value != null && !this.isWriting) {
			this.isWrittenByOther = true;
		}
	}

	boolean isWrittenByOther() {
		return this.isWrittenByOther;
	}

	@Override
	void startCycle() {
		super.startCycle();
		this.isWrittenByOther = false;
		this.effective = null;
	}

	@Override
	protected void decide(Entry entry) throws OpenemsNamedException {
		if (!(entry.request instanceof Request.ChannelValue request)) {
			throw new IllegalArgumentException(entry.request + " is no request for a Channel");
		}
		if (this.owner != null) {
			if (!isEqual(((Request.ChannelValue) this.owner.request).value(), request.value())) {
				entry.overriddenBy = this.owner.by.id();
			}
		} else if (this.isWrittenByOther) {
			entry.overriddenBy = Entry.OTHER;
		} else {
			this.write(request.value());
			this.owner = entry;
		}
	}

	private void write(Object value) throws OpenemsNamedException {
		this.isWriting = true;
		try {
			this.channel.setNextWriteValueFromObject(value);
		} finally {
			this.isWriting = false;
		}
	}

	@Override
	void afterControllers() throws OpenemsNamedException {
		if (this.owner != null) {
			final var requested = ((Request.ChannelValue) this.owner.request).value();
			if (this.isWrittenByOther) {
				this.write(requested);
			}
			this.effective = this.channel.getNextWriteValue().orElse(null);
			this.owner.isLimited = !isEqual(requested, this.effective);
		} else if (this.isWrittenByOther) {
			this.effective = this.channel.getNextWriteValue().orElse(null);
		}
	}

	private static boolean isEqual(Object a, Object b) {
		if (a instanceof Number x && b instanceof Number y) {
			return x.doubleValue() == y.doubleValue();
		}
		return a.equals(b);
	}

	@Override
	Entry active() {
		return this.owner;
	}

	@Override
	Object effective() {
		return this.effective;
	}
}
