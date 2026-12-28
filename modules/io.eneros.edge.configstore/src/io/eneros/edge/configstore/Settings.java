package io.eneros.edge.configstore;

import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * The settings of one configuration file, each as a fingerprint of its value.
 * Values are never kept, because they can be secrets.
 *
 * @param pid    the name of the file in Felix
 * @param id     the Component-ID, or the PID if there is none
 * @param values the fingerprint of each setting
 */
record Settings(String pid, String id, Map<String, String> values) {

	/** Values that OpenEMS or Felix write by themselves. They are no settings. */
	private static final Set<String> NOT_A_SETTING = Set.of("_lastchangeby", "_lastchangeat", "service.pid",
			"service.factorypid", "service.bundlelocation", "component.name", "component.id",
			"felix.fileinstall.filename");
	/** OpenEMS keeps peak values in the configuration of this Component. */
	private static final String SUM = "Core.Sum";
	private static final Set<String> SETTINGS_OF_SUM = Set.of("id", "alias", "enabled", "ignorestatecomponents");
	/** Stands for the type of the Component, which has no setting of its own. */
	private static final String TYPE = "(type)";

	static Settings of(String pid, Dictionary<?, ?> properties) {
		final var values = new TreeMap<String, String>();
		names(pid, properties).forEach(name -> values.put(name, fingerprint(text(properties.get(name)))));
		values.put(TYPE, String.valueOf(properties.get("service.factoryPid")));
		return new Settings(pid, id(pid, properties), values);
	}

	/** Returns the Component-ID, or the PID if there is none. */
	static String id(String pid, Dictionary<?, ?> properties) {
		return properties.get("id") instanceof String id && !id.isEmpty() ? id : pid;
	}

	/** Returns the names of the settings, without the values that are no settings. */
	static Set<String> names(String pid, Dictionary<?, ?> properties) {
		final var names = new TreeMap<String, String>(); // lower case, as written
		Collections.list(properties.keys()).forEach(n -> names.put(n.toString().toLowerCase(), n.toString()));
		final var result = new TreeSet<String>();
		names.forEach((lower, name) -> {
			if (isSetting(pid, lower, names.keySet())) {
				result.add(name);
			}
		});
		return result;
	}

	private static boolean isSetting(String pid, String name, Set<String> all) {
		if (NOT_A_SETTING.contains(name) || name.startsWith(":") || name.startsWith("_felix_")) {
			return false;
		}
		if (pid.equals(SUM)) {
			return SETTINGS_OF_SUM.contains(name);
		}
		if (name.endsWith(".target")) {
			// OpenEMS derives "ess.target" from "ess.id". Any other target is a setting.
			final var base = name.substring(0, name.length() - ".target".length());
			return !all.contains(base + ".id") && !all.contains(base + "_id") && !all.contains(base + ".ids");
		}
		return true;
	}

	/** Returns true for the entries that Felix keeps for itself. */
	static boolean isInternal(String pid, Dictionary<?, ?> properties) {
		return pid.equals("org_apache_felix_cm_impl_DynamicBindings") || properties.get("factory.pidList") != null
				|| properties.get("_felix_.cm.newConfiguration") != null;
	}

	private static String text(Object value) {
		if (value instanceof Collection<?> c) {
			return text(c.toArray());
		}
		if (value == null || !value.getClass().isArray()) {
			return String.valueOf(value);
		}
		final var result = new StringBuilder("[");
		for (var i = 0; i < Array.getLength(value); i++) {
			final var item = text(Array.get(value, i));
			result.append(item.length()).append(':').append(item);
		}
		return result.append(']').toString();
	}

	static String fingerprint(String text) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)), 0, 12);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // every Java has it
		}
	}

	/** Orders the settings by Component-ID. */
	static Map<String, Map<String, String>> byId(Collection<Settings> all) {
		final var result = new TreeMap<String, Map<String, String>>();
		all.stream().sorted((a, b) -> a.pid.compareTo(b.pid)) //
				.forEach(s -> result.put(result.containsKey(s.id) ? s.id + " (" + s.pid + ")" : s.id, s.values));
		return result;
	}

	/** Names what differs between two configurations, without values. */
	static JsonArray changes(Map<String, Map<String, String>> before, Map<String, Map<String, String>> after) {
		final var result = new JsonArray();
		for (var id : union(before.keySet(), after.keySet())) {
			final var old = before.get(id);
			final var now = after.get(id);
			if (Objects.equals(old, now)) {
				continue;
			}
			final var change = new JsonObject();
			change.addProperty("component", id);
			change.addProperty("change", old == null ? "created" : now == null ? "deleted" : "updated");
			if (old != null && now != null) {
				final var names = new JsonArray();
				union(old.keySet(), now.keySet()).stream().filter(n -> !Objects.equals(old.get(n), now.get(n)))
						.forEach(names::add);
				change.add("settings", names);
			}
			result.add(change);
		}
		return result;
	}

	private static Set<String> union(Set<String> a, Set<String> b) {
		final var result = new TreeSet<>(a);
		result.addAll(b);
		return result;
	}
}
