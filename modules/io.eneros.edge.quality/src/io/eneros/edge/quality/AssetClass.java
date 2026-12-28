package io.eneros.edge.quality;

import java.util.Locale;
import java.util.Set;

import io.openems.edge.battery.api.Battery;
import io.openems.edge.batteryinverter.api.SymmetricBatteryInverter;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.ess.api.SymmetricEss;
import io.openems.edge.ess.dccharger.api.EssDcCharger;
import io.openems.edge.meter.api.ElectricityMeter;

/** The kinds of assets, and the Channels of each that control depends on. */
enum AssetClass {
	/** Also PV inverters, which are meters in OpenEMS. */
	METER("ActivePower", "ActivePowerL1", "ActivePowerL2", "ActivePowerL3", "ReactivePower", "ReactivePowerL1",
			"ReactivePowerL2", "ReactivePowerL3"),
	STORAGE("Soc", "GridMode", "ActivePower", "ActivePowerL1", "ActivePowerL2", "ActivePowerL3", "ReactivePower",
			"DcDischargePower", "AllowedChargePower", "AllowedDischargePower"),
	BATTERY("Soc", "Voltage", "Current", "ChargeMaxCurrent", "DischargeMaxCurrent"), //
	INVERTER("GridMode", "ActivePower", "ReactivePower", "DcDischargePower"), //
	CHARGER("ActualPower"), //
	OTHER;

	private final Set<String> critical;

	private AssetClass(String... critical) {
		this.critical = Set.of(critical);
	}

	boolean isCritical(String channel) {
		return this.critical.contains(channel);
	}

	Set<String> critical() {
		return this.critical;
	}

	static AssetClass of(OpenemsComponent component) {
		return switch (component) {
		case SymmetricEss _ -> STORAGE;
		case Battery _ -> BATTERY;
		case SymmetricBatteryInverter _ -> INVERTER;
		case EssDcCharger _ -> CHARGER;
		case ElectricityMeter _ -> METER;
		default -> OTHER;
		};
	}

	/**
	 * Reads the name used in the settings.
	 *
	 * @param name the name, for example "storage"
	 * @return the class
	 * @throws IllegalArgumentException if there is no such class
	 */
	static AssetClass ofName(String name) {
		return valueOf(name.toUpperCase(Locale.ROOT));
	}
}
