package io.eneros.edge.quality;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.types.ChannelAddress;

/** After how many nanoseconds without a usable value a Channel is stale. */
final class Thresholds {

	static final int CRITICAL_SECONDS = 5;
	static final int OTHER_SECONDS = 60;

	private record Pair(long critical, long other) {
	}

	private static final Pair DEFAULT = new Pair(TimeUnit.SECONDS.toNanos(CRITICAL_SECONDS),
			TimeUnit.SECONDS.toNanos(OTHER_SECONDS));

	private final Map<AssetClass, Pair> ofClass = new EnumMap<>(AssetClass.class);
	private final Map<String, Long> ofChannel = new HashMap<>();
	private final List<String> faults = new ArrayList<>();

	/**
	 * Reads the settings. An entry that is not valid is left out, so that its
	 * default applies.
	 *
	 * @param classes  entries like "storage=5/60"
	 * @param channels entries like "meter0/ActivePower=10"
	 */
	Thresholds(String[] classes, String[] channels) {
		for (var entry : classes) {
			if (entry.isBlank()) {
				continue;
			}
			try {
				final var parts = entry.split("=", -1);
				final var seconds = parts[1].split("/", -1);
				if (parts.length != 2 || seconds.length != 2) {
					throw new IllegalArgumentException();
				}
				this.ofClass.put(AssetClass.ofName(parts[0].strip()), new Pair(nanos(seconds[0]), nanos(seconds[1])));
			} catch (IllegalArgumentException | IndexOutOfBoundsException e) {
				this.faults.add(entry);
			}
		}
		for (var entry : channels) {
			if (entry.isBlank()) {
				continue;
			}
			try {
				final var parts = entry.split("=", -1);
				if (parts.length != 2) {
					throw new IllegalArgumentException();
				}
				this.ofChannel.put(ChannelAddress.fromString(parts[0].strip()).toString(), nanos(parts[1]));
			} catch (IllegalArgumentException | IndexOutOfBoundsException | OpenemsNamedException e) {
				this.faults.add(entry);
			}
		}
	}

	private static long nanos(String seconds) {
		final var value = Integer.parseInt(seconds.strip());
		if (value < 1) {
			throw new IllegalArgumentException();
		}
		return TimeUnit.SECONDS.toNanos(value);
	}

	List<String> faults() {
		return this.faults;
	}

	/** A device counts as unreachable if no usable value arrives for this long. */
	long ofDevice(AssetClass assetClass) {
		return this.ofClass.getOrDefault(assetClass, DEFAULT).critical;
	}

	long ofChannel(AssetClass assetClass, String componentId, String channel) {
		final var single = this.ofChannel.get(componentId + "/" + channel);
		if (single != null) {
			return single;
		}
		final var pair = this.ofClass.getOrDefault(assetClass, DEFAULT);
		return assetClass.isCritical(channel) ? pair.critical : pair.other;
	}
}
