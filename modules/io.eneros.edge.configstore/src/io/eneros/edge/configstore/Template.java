package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.utils.JsonUtils;

/**
 * The configuration of a site for use at a similar one. It is a snapshot without
 * the values that differ per site, and without the parts that belong to the
 * gateway. See the Detailed Design Document, section 6.5.
 */
final class Template {

	static final String KIND = "template";

	/**
	 * These stay on the target gateway as they are, and are not in a template:
	 * connection to Backend, network, local users, and serial numbers of the devices.
	 */
	static final Set<String> OF_THE_GATEWAY = Set.of("Controller.Api.Backend", BackendGuard.BOUND_PID, "Core.Host",
			"Core.User", "Core.SerialNumber");
	/** The list of OpenEMS apps holds addresses and IDs of the other site. */
	private static final String APP_MANAGER = "Core.AppManager";
	private static final String APPS = "apps";

	/** Each site has to state these, also if the site before used the default. */
	private static final Set<String> ALWAYS = Set.of(Validation.TIMEZONE, "gridConnectionPointFuseLimit");

	/** An address, a location, or an identity. */
	private static final Pattern NAME = Pattern.compile(
			"siteid|ip|.*ipaddress|host|hostname|.*url|uri|proxyaddress|portname|.*serialnumber|clientid|topicprefix"
					+ "|postcode|zipcode|placename|latitude|longitude|timezone|subdivisioncode|countrycode");
	private static final Pattern LIMIT = Pattern.compile("power|limit|capacity|current|fuse");
	private static final Pattern ADDRESS = Pattern.compile("://|(?<![0-9.])[0-9]{1,3}(\\.[0-9]{1,3}){3}(?![0-9.])");

	private Template() {
	}

	/** One setting of one component. */
	private record Mark(String component, String setting) {

		private static Set<Mark> read(JsonObject params, String name) throws OpenemsNamedException {
			final var result = new HashSet<Mark>();
			if (params.has(name)) {
				for (var element : JsonUtils.getAsJsonArray(params, name)) {
					result.add(new Mark(JsonUtils.getAsString(element, "component"),
							JsonUtils.getAsString(element, "setting")));
				}
			}
			return result;
		}

		@Override
		public String toString() {
			return this.setting + " of " + this.component;
		}
	}

	/**
	 * Makes a template.
	 *
	 * @param snapshot the snapshot of a working site
	 * @param types    the component types
	 * @param params   {@code mark} and {@code unmark}, both optional: lists with
	 *                 {@code component} and {@code setting}
	 * @return the template
	 * @throws OpenemsNamedException if a mark does not fit
	 */
	static JsonObject make(Snapshot snapshot, ComponentTypes types, JsonObject params) throws OpenemsNamedException {
		final var marks = Mark.read(params, "mark");
		final var unmarks = Mark.read(params, "unmark");
		final var list = new JsonArray();
		for (var component : snapshot.components()) {
			if (OF_THE_GATEWAY.contains(component.type())) {
				continue;
			}
			if (component.type().equals(APP_MANAGER)) {
				component.settings().remove(APPS);
			}
			final var marked = new TreeSet<String>();
			component.settings().forEach((name, value) -> {
				if (differsPerSite(types.get(component.type()), name, value)) {
					marked.add(name);
				}
			});
			if (component.type().equals(Validation.META)) {
				marked.addAll(ALWAYS);
			}
			for (var name : component.settings().keySet()) {
				if (marks.remove(new Mark(component.id(), name))) {
					if (name.equals("id") || name.equals("enabled")) {
						throw new OpenemsException("The setting " + name + " of " + component.id() + " cannot be marked");
					}
					marked.add(name);
				}
			}
			for (var name : List.copyOf(marked)) {
				if (unmarks.remove(new Mark(component.id(), name))) {
					marked.remove(name);
				}
			}
			final var json = Snapshot.toJson(component);
			final var names = new JsonArray();
			for (var name : marked) {
				json.getAsJsonObject("settings").remove(name); // its type stays
				names.add(name);
			}
			json.add("siteValues", names);
			list.add(json);
		}
		if (!marks.isEmpty()) {
			throw new OpenemsException("These settings do not exist, or are a secret or part of the gateway: " + marks);
		}
		if (!unmarks.isEmpty()) {
			throw new OpenemsException("These settings are not marked: " + unmarks);
		}
		if (list.isEmpty()) {
			throw new OpenemsException("This site has no components for a template");
		}
		final var result = new JsonObject();
		result.addProperty("kind", KIND);
		result.addProperty("format", Snapshot.FORMAT);
		result.addProperty("version", snapshot.version());
		result.add("components", list);
		return result;
	}

	private static boolean differsPerSite(ComponentTypes.Type type, String name, Object value) {
		if (value instanceof Boolean || Value.isEmpty(value)) {
			return false;
		}
		final var lower = name.toLowerCase();
		if (NAME.matcher(lower).matches() || Value.texts(value).stream().anyMatch(t -> ADDRESS.matcher(t).find())) {
			return true;
		}
		if (!(value instanceof Number) || !LIMIT.matcher(lower).find()) {
			return false;
		}
		final var setting = type == null ? null : type.settings().get(lower);
		// A limit that nobody has changed does not come from the site
		return setting == null || !setting.defaultValue().isJsonPrimitive()
				|| !setting.defaultValue().getAsString().equals(value.toString());
	}

	/**
	 * Puts the values of a site into a template.
	 *
	 * @param template the template
	 * @param values   {@code component}, {@code setting}, and {@code value} of each
	 *                 marked setting
	 * @param types    the component types
	 * @return the {@link Snapshot} for the site
	 * @throws OpenemsNamedException if a value is missing or does not fit
	 */
	static Snapshot fill(JsonObject template, JsonArray values, ComponentTypes types) throws OpenemsNamedException {
		if (!isTemplate(template)) {
			throw new OpenemsException("This is not a template");
		}
		final var entered = new HashMap<Mark, JsonElement>();
		for (var element : values) {
			final var mark = new Mark(JsonUtils.getAsString(element, "component"),
					JsonUtils.getAsString(element, "setting"));
			if (entered.put(mark, JsonUtils.getSubElement(element, "value")) != null) {
				throw new OpenemsException("The value for " + mark + " is entered twice");
			}
		}
		final var missing = new ArrayList<String>();
		final var list = new JsonArray();
		for (var element : JsonUtils.getAsJsonArray(template, "components")) {
			final var component = JsonUtils.getAsJsonObject(element).deepCopy();
			final var id = JsonUtils.getAsString(component, "id");
			final var type = JsonUtils.getAsString(component, "type");
			if (OF_THE_GATEWAY.contains(type)) {
				throw new OpenemsException("The template holds " + id + ", which belongs to the gateway");
			}
			for (var name : JsonUtils.getAsJsonArray(component, "siteValues")) {
				final var mark = new Mark(id, JsonUtils.getAsString(name));
				final var value = entered.remove(mark);
				if (value == null) {
					missing.add(mark.toString());
				} else {
					check(mark, value, JsonUtils.getAsJsonObject(component, "valueTypes"));
					JsonUtils.getAsJsonObject(component, "settings").add(mark.setting, value);
				}
			}
			component.remove("siteValues");
			list.add(component);
		}
		if (!missing.isEmpty()) {
			throw new OpenemsException("Enter the values of this site for: " + String.join(", ", missing));
		}
		if (!entered.isEmpty()) {
			throw new OpenemsException("The template does not ask for " + entered.keySet());
		}
		final var snapshot = new JsonObject();
		snapshot.add("format", template.get("format"));
		snapshot.add("version", template.get("version"));
		snapshot.add("components", list);
		return Snapshot.from(snapshot, types);
	}

	private static void check(Mark mark, JsonElement value, JsonObject valueTypes) throws OpenemsNamedException {
		if (UpdateRequest.isMasked(value)) {
			throw new OpenemsException("The value for " + mark + " is a hidden value instead of the real one");
		}
		final Object read;
		try {
			read = Value.read(value,
					valueTypes.has(mark.setting) ? JsonUtils.getAsString(valueTypes, mark.setting) : null);
		} catch (OpenemsException e) {
			throw new OpenemsException("The value for " + mark + " does not have the right type");
		}
		if (Value.isEmpty(read)) {
			throw new OpenemsException("The value for " + mark + " is empty");
		}
	}

	static boolean isTemplate(JsonObject json) {
		return json.has("kind") && json.get("kind").isJsonPrimitive() && json.get("kind").getAsString().equals(KIND);
	}
}
