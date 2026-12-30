package io.eneros.edge.modes;

import java.util.ArrayList;
import java.util.List;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.ess.api.ManagedSymmetricEss;
import io.openems.edge.ess.api.MetaEss;
import io.openems.edge.ess.api.SymmetricEss;

/**
 * The measured power of a battery, and whether a new value has arrived. A cluster
 * of OpenEMS sets its own power only when the power of one of its batteries
 * changes, so a cluster at rest would never send a new value. Its batteries are
 * watched instead.
 */
final class BatteryPower {

	private final List<Arrivals> arrivals = new ArrayList<>();
	private List<SymmetricEss> batteries = List.of();

	/** Watches this battery, or each battery of this cluster, from now on. */
	void watch(ManagedSymmetricEss battery, ComponentManager componentManager) {
		final var parts = new ArrayList<SymmetricEss>();
		if (battery instanceof MetaEss cluster) {
			// A battery that is switched off or missing is no part of the cluster, as in OpenEMS
			final var ids = List.of(cluster.getEssIds());
			for (var component : componentManager.getEnabledComponents()) {
				if (component instanceof SymmetricEss part && ids.contains(component.id())) {
					parts.add(part);
				}
			}
		}
		this.batteries = parts.isEmpty() ? List.of(battery) : List.copyOf(parts);
		while (this.arrivals.size() > this.batteries.size()) {
			this.arrivals.removeLast().close();
		}
		while (this.arrivals.size() < this.batteries.size()) {
			this.arrivals.add(new Arrivals());
		}
		for (var i = 0; i < this.batteries.size(); i++) {
			this.arrivals.get(i).watch(this.batteries.get(i).getActivePowerChannel());
		}
	}

	/** Returns true if every battery has sent a new value. */
	boolean hasArrived() {
		return !this.arrivals.isEmpty() && this.arrivals.stream().allMatch(Arrivals::hasArrived);
	}

	/** Gets the power of the battery that is watched, or the sum of the cluster, in W. */
	int get() throws OpenemsNamedException {
		var result = 0;
		for (var battery : this.batteries) {
			result += battery.getActivePower().getOrError();
		}
		return result;
	}

	/** Waits for the next values. */
	void reset() {
		this.arrivals.forEach(Arrivals::reset);
	}

	void close() {
		this.arrivals.forEach(Arrivals::close);
		this.arrivals.clear();
		this.batteries = List.of();
	}
}
