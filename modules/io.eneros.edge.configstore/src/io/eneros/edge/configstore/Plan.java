package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * The changes for a restore, for entering secrets, or for the release of the
 * Controllers. Everything is worked out before the first change is made.
 *
 * @param writes  the changes, in their order
 * @param pending what is left to do afterwards
 */
record Plan(List<Write> writes, Pending pending) {

	/**
	 * One changed configuration file.
	 *
	 * @param pid        the PID, or null for a new file of a factory
	 * @param type       the component type
	 * @param properties the new content, or null to delete the file
	 */
	record Write(String pid, String type, Hashtable<String, Object> properties) {
	}

	private static final String BACKEND = "Controller.Api.Backend";

	/**
	 * These belong to the gateway and not to the snapshot. Without them, Edge would
	 * lose Backend, or accept remote changes that name no version.
	 */
	private static final Set<String> KEPT = Set.of(BACKEND, BackendGuard.BOUND_PID);

	/** The Scheduler runs these too, but they control nothing. */
	private static final Set<String> STAY_ON = Set.of(BACKEND, "Controller.Api.Websocket", "Controller.Debug.Log",
			"Controller.Debug.DetailedLog");

	/**
	 * Plans a restore. Afterwards, the configuration matches the snapshot, except for
	 * what {@link Pending} lists and for the connection to Backend.
	 *
	 * @param snapshot the snapshot
	 * @param files    the configuration files by PID
	 * @param types    the component types
	 * @return the {@link Plan}
	 * @throws OpenemsException if it cannot be restored on this Edge
	 */
	static Plan restore(Snapshot snapshot, Map<String, Dictionary<String, Object>> files, ComponentTypes types)
			throws OpenemsException {
		return restore(snapshot, files, types, KEPT);
	}

	/**
	 * Plans to load a template with the values of this site. This is a restore that
	 * also keeps the network settings and the local users of the gateway.
	 *
	 * @param filled the filled template
	 * @param files  the configuration files by PID
	 * @param types  the component types
	 * @return the {@link Plan}
	 * @throws OpenemsException if it cannot be loaded on this Edge
	 */
	static Plan load(Snapshot filled, Map<String, Dictionary<String, Object>> files, ComponentTypes types)
			throws OpenemsException {
		return restore(filled, files, types, Template.OF_THE_GATEWAY);
	}

	/** Returns the configuration files as they are after this plan. */
	Map<String, Dictionary<String, Object>> after(Map<String, Dictionary<String, Object>> files) {
		final var result = new TreeMap<>(files);
		for (var write : this.writes) {
			if (write.properties == null) {
				result.remove(write.pid);
				continue;
			}
			final var file = new Hashtable<>(write.properties);
			final var before = write.pid == null ? null : files.get(write.pid);
			if (write.pid == null || before != null && before.get("service.factoryPid") != null) {
				file.put("service.factoryPid", write.type);
			}
			result.put(write.pid != null ? write.pid : write.type + "." + file.get("id"), file);
		}
		return result;
	}

	private static Plan restore(Snapshot snapshot, Map<String, Dictionary<String, Object>> files, ComponentTypes types,
			Set<String> keep) throws OpenemsException {
		final var existing = new HashMap<String, String>(); // PID by key
		final var deletes = new TreeSet<String>();
		final var kept = new HashSet<String>();
		final var ids = new HashSet<String>();
		for (var file : files.entrySet()) {
			final var type = Snapshot.typeOf(file.getKey(), file.getValue());
			final var isFactory = file.getValue().get("service.factoryPid") != null;
			final var id = Settings.id(file.getKey(), file.getValue());
			if (keep.contains(type)) {
				kept.add(type);
				ids.add(id);
			} else if (existing.putIfAbsent(type + "|" + (isFactory ? id : ""), file.getKey()) != null) {
				deletes.add(file.getKey()); // a second file with the same ID
			}
		}

		final var writes = new ArrayList<Write>();
		final var items = new ArrayList<Pending.Item>();
		for (var component : snapshot.components()) {
			if (kept.contains(component.type())) {
				continue;
			}
			if (!ids.add(component.id())) {
				throw new OpenemsException(
						"The component ID " + component.id() + " is used by the Backend connection of this Edge");
			}
			final var type = types.get(component.type());
			final var pid = existing.remove(component.key());
			final var before = pid == null ? null : files.get(pid);
			final var after = content(pid, before, component);
			final var missing = new TreeSet<String>();
			for (var name : component.secrets()) {
				if (before != null && !Value.isEmpty(before.get(name))) {
					after.put(name, before.get(name)); // the secret that the gateway holds now
				} else {
					missing.add(name);
				}
			}
			final var isOn = Pending.isOn(after);
			if (!missing.isEmpty() && (type == null || !type.canBeOff())) {
				items.add(new Pending.Item(component.type(), component.id(), isOn, false, missing, component));
				continue; // it cannot be inactive, so it is not changed yet
			}
			final var isHeld = isOn && type != null && type.canBeOff() && type.isController()
					&& !STAY_ON.contains(component.type());
			if (isHeld || !missing.isEmpty()) {
				items.add(new Pending.Item(component.type(), component.id(), isOn, isHeld, missing, null));
				after.put("enabled", false);
			}
			if (!isSame(pid, component, before, after)) {
				writes.add(new Write(pid != null ? pid : component.isFactory() ? null : component.type(),
						component.type(), after));
			}
		}
		deletes.addAll(existing.values());
		deletes.forEach(pid -> writes.add(new Write(pid, Snapshot.typeOf(pid, files.get(pid)), null)));
		writes.sort(Comparator.comparingInt(w -> {
			final var type = types.get(w.type);
			// Controllers first, so that none runs with half of the new configuration
			return type != null && type.isController() ? 0 : w.properties == null ? 1 : 2;
		}));
		return new Plan(writes, new Pending(snapshot.version(), items));
	}

	/** Takes values that are no settings from the file, and all settings from the snapshot. */
	private static Hashtable<String, Object> content(String pid, Dictionary<String, Object> before,
			Snapshot.Component component) {
		final var result = new Hashtable<String, Object>();
		if (before != null) {
			final var settings = Settings.names(pid, before);
			Collections.list(before.keys()).stream()
					// OpenEMS derives each other ".target" again
					.filter(k -> !settings.contains(k) && !k.startsWith("service.") && !k.endsWith(".target"))
					.forEach(k -> result.put(k, before.get(k)));
		}
		result.putAll(component.settings());
		return result;
	}

	private static boolean isSame(String pid, Snapshot.Component component, Dictionary<String, Object> before,
			Hashtable<String, Object> after) {
		if (before == null) {
			return false;
		}
		final var complete = new Hashtable<>(after);
		if (component.isFactory()) {
			complete.put("service.factoryPid", component.type());
		}
		return Settings.of(pid, before).equals(Settings.of(pid, complete));
	}

	/**
	 * Plans to enter secrets. A component is switched on as soon as it has all of
	 * them, except a Controller that waits for its release.
	 *
	 * @param secrets {@code component}, {@code setting}, and {@code value} of each. Can
	 *                be empty if a user has entered them with ordinary changes
	 * @param pending what is left to do now
	 * @param files   the configuration files by PID
	 * @return the {@link Plan}
	 * @throws OpenemsNamedException if a secret is not asked for, or holds no real value
	 */
	static Plan enterSecrets(JsonArray secrets, Pending pending, Map<String, Dictionary<String, Object>> files)
			throws OpenemsNamedException {
		final var open = pending.open(files);
		final var entered = new LinkedHashMap<String, Map<String, Object>>();
		for (var element : secrets) {
			final var id = JsonUtils.getAsString(element, "component");
			final var name = JsonUtils.getAsString(element, "setting");
			if (open.stream().noneMatch(o -> o.item().id().equals(id) && o.missing().contains(name))) {
				throw new OpenemsException("No restore waits for the secret " + name + " of " + id);
			}
			if (entered.computeIfAbsent(id, _ -> new HashMap<>()).put(name,
					secret(id, name, JsonUtils.getSubElement(element, "value"))) != null) {
				throw new OpenemsException("The secret " + name + " of " + id + " is entered twice");
			}
		}
		final var writes = new ArrayList<Write>();
		final var items = new ArrayList<Pending.Item>();
		for (var o : open) {
			final var item = o.item();
			final var values = entered.getOrDefault(item.id(), Map.of());
			final var missing = new TreeSet<>(o.missing());
			missing.removeAll(values.keySet());
			if (item.waiting() != null && !missing.isEmpty()) {
				if (!values.isEmpty()) {
					throw new OpenemsException(item.id() + " cannot be switched off, so enter all of its secrets together: "
							+ item.missing());
				}
				items.add(item);
				continue;
			}
			final Hashtable<String, Object> after;
			if (item.waiting() != null) {
				after = content(o.pid(), o.file(), item.waiting());
				for (var name : item.waiting().secrets()) {
					if (o.file() != null && !Value.isEmpty(o.file().get(name))) {
						after.put(name, o.file().get(name));
					}
				}
			} else {
				after = copy(o.file());
			}
			after.putAll(values);
			final var isFinished = missing.isEmpty() && !item.isHeld();
			if (isFinished && item.waiting() == null) {
				after.put("enabled", item.isOn());
			}
			if (!isFinished) {
				items.add(item);
			}
			if (!values.isEmpty() || isFinished) {
				writes.add(new Write(o.pid() != null || item.waiting().isFactory() ? o.pid() : item.type(), item.type(),
						after));
			}
		}
		if (writes.isEmpty()) {
			throw new OpenemsException("No secret was entered");
		}
		return new Plan(writes, items.isEmpty() ? Pending.NONE : new Pending(pending.version(), items));
	}

	private static Object secret(String id, String name, JsonElement value) throws OpenemsException {
		if (UpdateRequest.isMasked(value)) {
			throw new OpenemsException("The secret " + name + " of " + id + " is a hidden value instead of the real one");
		}
		final var type = value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? "Long" : null;
		final var result = value.isJsonNull() || value.isJsonObject() ? "" : Value.read(value, type);
		if (result instanceof Boolean || Value.isEmpty(result)) {
			throw new OpenemsException("The secret " + name + " of " + id + " is empty");
		}
		return result;
	}

	/**
	 * Plans the release of the Controllers. A Controller that still needs a secret is
	 * switched on later, when the secret is entered.
	 *
	 * @param pending what is left to do now
	 * @param files   the configuration files by PID
	 * @return the {@link Plan}
	 * @throws OpenemsException if no Controller waits
	 */
	static Plan release(Pending pending, Map<String, Dictionary<String, Object>> files) throws OpenemsException {
		final var open = pending.open(files);
		if (open.stream().noneMatch(o -> o.item().isHeld())) {
			throw new OpenemsException("No Controller waits for a release");
		}
		final var writes = new ArrayList<Write>();
		final var items = new ArrayList<Pending.Item>();
		for (var o : open) {
			final var item = o.item();
			if (!item.isHeld()) {
				items.add(item);
			} else if (o.missing().isEmpty()) {
				final var after = copy(o.file());
				after.put("enabled", true);
				writes.add(new Write(o.pid(), item.type(), after));
			} else {
				items.add(new Pending.Item(item.type(), item.id(), item.isOn(), false, item.missing(), null));
			}
		}
		return new Plan(writes, items.isEmpty() ? Pending.NONE : new Pending(pending.version(), items));
	}

	private static Hashtable<String, Object> copy(Dictionary<String, Object> file) {
		final var result = new Hashtable<String, Object>();
		Collections.list(file.keys()).stream().filter(k -> !k.startsWith("service."))
				.forEach(k -> result.put(k, file.get(k)));
		return result;
	}
}
