package io.eneros.edge.quality;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import io.eneros.edge.quality.api.Quality;
import io.openems.common.channel.AccessMode;
import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.channel.value.Value;
import io.openems.edge.common.component.OpenemsComponent;

/**
 * Records when each value of one Component arrives from its device.
 *
 * <p>
 * OpenEMS keeps some values of a device that does not answer: the values of a
 * register block until that block is tried again, and energy values always. Its
 * own failure flag can be more than a minute late. See GitHub issue #158.
 */
final class DeviceWatch {

	/**
	 * The values of one answer arrive one after the other. An empty value belongs
	 * to an answer, not to a failure, if a usable value arrived this shortly before.
	 */
	private static final long SAME_ANSWER_NS = Duration.ofMillis(100).toNanos();

	/** The arrival times of one Channel. */
	private final class Arrivals {
		private final Channel<?> channel;
		private final Consumer<?> callback;
		private volatile Long usable;
		private volatile Long empty;

		private <T> Arrivals(Channel<T> channel) {
			this.channel = channel;
			this.seed(channel.getNextValue());
			this.callback = channel.onSetNextValue(this::onValue);
		}

		/** Takes over a value that arrived before this module started. */
		private void seed(Value<?> value) {
			if (value.isDefined()) {
				final var age = Duration.between(value.getTimestamp(), LocalDateTime.now());
				final var arrived = DeviceWatch.this.clock.getAsLong() - Math.max(0, age.toNanos());
				this.usable = arrived;
				DeviceWatch.this.arrived(arrived);
			}
		}

		private void onValue(Value<?> value) {
			final var now = DeviceWatch.this.clock.getAsLong();
			if (value.isDefined()) {
				this.usable = now;
				DeviceWatch.this.arrived(now);
			} else {
				this.empty = now;
			}
		}
	}

	final OpenemsComponent component;
	final AssetClass assetClass;

	private final LongSupplier clock;
	private final Map<String, Arrivals> channels = new ConcurrentHashMap<>();
	private volatile Long lastUsable;

	/**
	 * Starts to watch a Component.
	 *
	 * @param component the Component
	 * @param clock     a clock in nanoseconds that is not changed by time
	 *                  synchronization
	 */
	DeviceWatch(OpenemsComponent component, LongSupplier clock) {
		this.component = component;
		this.assetClass = AssetClass.of(component);
		this.clock = clock;
		this.addNewChannels();
	}

	private synchronized void arrived(long at) {
		if (this.lastUsable == null || at - this.lastUsable > 0) {
			this.lastUsable = at;
		}
	}

	/** Some drivers add Channels only after they have read the device. */
	void addNewChannels() {
		for (var channel : this.component.channels()) {
			// Channels with register information are read from the device
			if (channel.getMetaInfo() != null && channel.channelDoc().getAccessMode() != AccessMode.WRITE_ONLY) {
				this.channels.computeIfAbsent(channel.channelId().id(), _ -> new Arrivals(channel));
			}
		}
	}

	void close() {
		this.channels.values().forEach(a -> a.channel.removeOnSetNextValueCallback(a.callback));
		this.channels.clear();
	}

	/** Whether the Component reads a device itself. */
	boolean hasDevice() {
		return !this.channels.isEmpty();
	}

	Collection<String> channels() {
		return this.channels.keySet();
	}

	boolean reads(String channel) {
		return this.channels.containsKey(channel);
	}

	boolean isReachable(Thresholds thresholds) {
		final var last = this.lastUsable;
		return last != null && this.clock.getAsLong() - last <= thresholds.ofDevice(this.assetClass);
	}

	/**
	 * Gets the quality of a Channel that is read from the device.
	 *
	 * @param channel    the Channel-ID
	 * @param thresholds the {@link Thresholds}
	 * @return the quality
	 */
	Quality quality(String channel, Thresholds thresholds) {
		final var arrivals = this.channels.get(channel);
		final var empty = arrivals.empty;
		final var usable = arrivals.usable;
		final var last = this.lastUsable;
		if (last == null || !this.isReachable(thresholds)) {
			return Quality.COMMUNICATION_FAILED;
		}
		if (empty != null && (usable == null || empty - usable > 0)) {
			// Did the device still answer when the value became empty?
			return last - empty >= -SAME_ANSWER_NS ? Quality.INVALID : Quality.COMMUNICATION_FAILED;
		}
		if (usable == null) {
			return Quality.UNAVAILABLE;
		}
		final var limit = thresholds.ofChannel(this.assetClass, this.component.id(), channel);
		return this.clock.getAsLong() - usable > limit ? Quality.STALE : Quality.VALID;
	}

	/**
	 * Gets the worst state of the control-critical Channels, for values that are
	 * calculated from them.
	 *
	 * @param thresholds the {@link Thresholds}
	 * @return the quality
	 */
	Quality critical(Thresholds thresholds) {
		return this.channels.keySet().stream() //
				.filter(this.assetClass::isCritical) //
				.map(c -> this.quality(c, thresholds)) //
				.reduce(this.isReachable(thresholds) ? Quality.VALID : Quality.COMMUNICATION_FAILED, Quality::worse);
	}
}
