package io.eneros.edge.configstore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.Map;
import java.util.TreeMap;

import org.apache.felix.cm.PersistenceManager;

/** Configuration files in memory. They outlive a {@link VersionStore}, like files on a disk. */
class Files implements PersistenceManager {

	final Map<String, Dictionary<String, Object>> all = new TreeMap<>();

	static Dictionary<String, Object> file(String pid, Object... settings) {
		final var result = new Hashtable<String, Object>();
		result.put("service.pid", pid);
		for (var i = 0; i < settings.length; i += 2) {
			result.put((String) settings[i], settings[i + 1]);
		}
		return result;
	}

	@Override
	public boolean exists(String pid) {
		return this.all.containsKey(pid);
	}

	@Override
	public Dictionary<String, Object> load(String pid) throws IOException {
		if (!this.all.containsKey(pid)) {
			throw new IOException("no " + pid);
		}
		return copy(this.all.get(pid));
	}

	@Override
	public Enumeration<Dictionary<String, Object>> getDictionaries() {
		return Collections.enumeration(new ArrayList<>(this.all.values()));
	}

	@Override
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public void store(String pid, Dictionary properties) {
		this.all.put(pid, copy(properties));
	}

	@Override
	public void delete(String pid) {
		this.all.remove(pid);
	}

	private static Dictionary<String, Object> copy(Dictionary<String, Object> d) {
		final var result = new Hashtable<String, Object>();
		Collections.list(d.keys()).forEach(k -> result.put(k, d.get(k)));
		return result;
	}
}
