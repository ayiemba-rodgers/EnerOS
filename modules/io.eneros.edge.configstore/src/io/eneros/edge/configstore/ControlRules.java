package io.eneros.edge.configstore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonNull;

import io.eneros.edge.configstore.LimitRules.Found;

/**
 * Checks that each enabled Controller can control its assets, that no asset is
 * controlled twice, and that one Scheduler runs every Controller. See the Detailed
 * Design Document, section 6.3.
 */
final class ControlRules {

	static final String FIXED_ORDER = "Scheduler.FixedOrder";
	static final String SCHEDULER = "io.openems.edge.scheduler.api.Scheduler";
	static final String BATTERY = "io.openems.edge.ess.api.ManagedSymmetricEss";
	static final String INVERTER = "io.openems.edge.pvinverter.api.ManagedSymmetricPvInverter";

	/** The settings that name an asset, in lower case. A few Controllers use "ess". */
	private static final List<String> BATTERY_SETTINGS = List.of("ess.id", "ess.ids", "ess");
	private static final List<String> INVERTER_SETTINGS = List.of("pvinverter.id", "pvinverter.ids");
	private static final String BATTERY_INVERTER_SETTING = "batteryinverter.id";
	/** Their names differ between the drivers of OpenEMS. */
	private static final List<String> READ_ONLY_SETTINGS = List.of("readOnly", "readOnlyMode");
	/** In this mode, the device follows its own control. */
	private static final String CONTROL_MODE = "controlMode";
	private static final String INTERNAL = "INTERNAL";
	private static final String ENEROS = "EnerOS.";
	/** They set no active power, so they do not disturb an EnerOS Controller. */
	private static final Set<String> ONLY_REACTIVE_POWER = Set.of("Controller.Asymmetric.BalancingCosPhi",
			"Controller.Asymmetric.FixReactivePower", "Controller.Symmetric.FixReactivePower",
			"Controller.Ess.ReactivePowerVoltageCharacteristic");
	private static final int MAX_DEPTH = 4;

	private record Component(String id, String type, Map<String, Object> settings, ComponentTypes.Type known) {

		boolean isEnabled() {
			return !this.text("enabled").equalsIgnoreCase("false");
		}

		boolean isEneros() {
			return this.type.startsWith(ENEROS);
		}

		/** Returns the value, or the default of the type, or an empty text. */
		String text(String name) {
			final var value = this.settings.get(name.toLowerCase());
			if (value != null) {
				return value.toString();
			}
			final var setting = this.known == null ? null : this.known.settings().get(name.toLowerCase());
			return setting == null || setting.defaultValue() instanceof JsonNull
					|| !setting.defaultValue().isJsonPrimitive() ? "" : setting.defaultValue().getAsString();
		}

		/** Returns the name of a setting as OpenEMS writes it. */
		String nameOf(String setting) {
			final var known = this.known.settings().get(setting.toLowerCase());
			return known == null ? setting : known.name();
		}

		List<String> texts(String name) {
			return Validation.elements(this.settings.get(name.toLowerCase())).stream().map(Object::toString)
					.filter(t -> !t.isBlank()).toList();
		}
	}

	/**
	 * What a Controller controls.
	 *
	 * @param setting the setting that names it
	 * @param name    the Component-ID or the address of a Channel, as it is set
	 * @param parts   the devices, or the address of a Channel
	 */
	private record Asset(String setting, String name, Set<String> parts) {
	}

	private final Map<String, Component> components = new TreeMap<>();
	private final Found found;

	private ControlRules(Found found) {
		this.found = found;
	}

	/**
	 * Finds the faults.
	 *
	 * @param files the configuration files by PID
	 * @param types the component types
	 * @param found takes the faults
	 */
	static void check(Map<String, Dictionary<String, Object>> files, ComponentTypes types, Found found) {
		if (types.get(SiteRules.SITE) == null || types.get(FIXED_ORDER) == null) {
			return; // this Edge does not run the Controllers of EnerOS
		}
		final var rules = new ControlRules(found);
		files.forEach((pid, file) -> {
			final var settings = new HashMap<String, Object>();
			Settings.names(pid, file).forEach(name -> settings.put(name.toLowerCase(), file.get(name)));
			final var type = Snapshot.typeOf(pid, file);
			rules.components.put(Settings.id(pid, file),
					new Component(Settings.id(pid, file), type, settings, types.get(type)));
		});
		final var controllers = rules.components.values().stream()
				.filter(c -> c.known() != null && c.known().isController() && c.isEnabled()).toList();
		rules.checkOrder(controllers);
		final var assets = new HashMap<String, List<Asset>>();
		for (var controller : controllers) {
			rules.checkDevices(controller, BATTERY_SETTINGS, "ess.ids", BATTERY, "names no battery that can be controlled");
			rules.checkDevices(controller, INVERTER_SETTINGS, "pvinverter.ids", INVERTER,
					"names no solar inverter that can be controlled");
			assets.put(controller.id(), rules.assetsOf(controller));
		}
		for (var i = 0; i < controllers.size(); i++) {
			for (var j = i + 1; j < controllers.size(); j++) {
				final var a = controllers.get(i);
				final var b = controllers.get(j);
				// The fault stands at the Controller of OpenEMS, because it is the one to remove
				final var isFirst = b.isEneros() && !a.isEneros();
				rules.checkTwice(isFirst ? a : b, isFirst ? b : a, assets);
			}
		}
	}

	/** Returns true for a setting that names a Channel that the Controller writes. */
	static boolean isWritten(String setting) {
		return setting.equalsIgnoreCase("startChannel") || setting.toLowerCase().contains("outputchannel");
	}

	// ---- order ----

	private void checkOrder(List<Component> controllers) {
		final var schedulers = this.components.values().stream()
				.filter(c -> c.known() != null && c.known().natures().contains(SCHEDULER) && c.isEnabled()).toList();
		final var places = new TreeSet<String>();
		for (var scheduler : schedulers) {
			if (!scheduler.type().equals(FIXED_ORDER)) {
				this.found.add(scheduler.id(), "(type)", "is not " + FIXED_ORDER, scheduler.type());
				return; // the places are not known
			}
			places.addAll(scheduler.texts("controllers.ids"));
		}
		schedulers.stream().skip(1)
				.forEach(s -> this.found.add(s.id(), "(type)", "is a second Scheduler", s.type()));
		controllers.stream().filter(c -> !places.contains(c.id()))
				.forEach(c -> this.found.add(c.id(), "place in the Scheduler", "is missing", null));
	}

	// ---- devices that can be controlled ----

	private void checkDevices(Component controller, List<String> settings, String parts, String nature, String text) {
		for (var setting : settings) {
			for (var name : controller.texts(setting)) {
				for (var device : this.partsOf(name, parts, 0)) {
					final var component = this.components.get(device);
					if (component == null || component.known() == null) {
						continue; // the check of all references names it
					}
					if (!component.known().natures().contains(nature)) {
						this.found.add(controller.id(), controller.nameOf(setting), text, device);
					} else {
						this.checkReadOnly(component);
						component.texts(BATTERY_INVERTER_SETTING).stream().map(this.components::get)
								.filter(c -> c != null).forEach(this::checkReadOnly);
					}
				}
			}
		}
	}

	/** Such a device ignores its setpoints without a message. */
	private void checkReadOnly(Component device) {
		for (var setting : READ_ONLY_SETTINGS) {
			if (device.text(setting).equalsIgnoreCase("true")) {
				this.found.add(device.id(), setting, "is on, but a Controller controls it", null);
			}
		}
		if (device.text(CONTROL_MODE).equals(INTERNAL)) {
			this.found.add(device.id(), CONTROL_MODE, "is " + INTERNAL + ", but a Controller controls it", null);
		}
	}

	private Collection<String> partsOf(String asset, String setting, int depth) {
		final var component = this.components.get(asset);
		final var parts = component == null ? List.<String>of() : component.texts(setting);
		if (parts.isEmpty() || depth > MAX_DEPTH) {
			return List.of(asset);
		}
		return parts.stream().flatMap(p -> this.partsOf(p, setting, depth + 1).stream()).toList();
	}

	// ---- assets that are controlled twice ----

	private List<Asset> assetsOf(Component controller) {
		final var result = new ArrayList<Asset>();
		BATTERY_SETTINGS.forEach(s -> controller.texts(s)
				.forEach(n -> result.add(new Asset(s, n, new TreeSet<>(this.partsOf(n, "ess.ids", 0))))));
		INVERTER_SETTINGS.forEach(s -> controller.texts(s)
				.forEach(n -> result.add(new Asset(s, n, new TreeSet<>(this.partsOf(n, "pvinverter.ids", 0))))));
		controller.settings().keySet().stream().filter(ControlRules::isWritten).sorted().forEach(s -> controller.texts(s)
				.forEach(address -> result.add(new Asset(s, address, Set.of(address)))));
		return result;
	}

	private void checkTwice(Component controller, Component other, Map<String, List<Asset>> assets) {
		if (!other.isEneros() || ONLY_REACTIVE_POWER.contains(controller.type())) {
			return;
		}
		for (var asset : assets.get(controller.id())) {
			for (var second : assets.get(other.id())) {
				// Controllers of EnerOS share a battery by the order, if both name it in the same way
				final var mayShare = controller.isEneros() && !controller.type().equals(other.type())
						&& asset.name().equals(second.name());
				if (!mayShare && overlap(asset, second)) {
					this.found.add(controller.id(), controller.nameOf(asset.setting()),
							"names an asset that " + other.id() + " controls", asset.name());
					break;
				}
			}
		}
	}

	private static boolean overlap(Asset a, Asset b) {
		return a.parts().stream().anyMatch(x -> b.parts().stream()
				.anyMatch(y -> x.equals(y) || x.startsWith(y + "/") || y.startsWith(x + "/")));
	}
}
