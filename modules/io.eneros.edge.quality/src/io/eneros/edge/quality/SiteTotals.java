package io.eneros.edge.quality;

import static io.eneros.edge.quality.SiteTotals.Group.CHARGER;
import static io.eneros.edge.quality.SiteTotals.Group.GENSET;
import static io.eneros.edge.quality.SiteTotals.Group.GRID;
import static io.eneros.edge.quality.SiteTotals.Group.MANAGED;
import static io.eneros.edge.quality.SiteTotals.Group.PRODUCTION;
import static io.eneros.edge.quality.SiteTotals.Group.STORAGE;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import io.openems.common.types.MeterType;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.sum.SumOptions;
import io.openems.edge.ess.api.SymmetricEss;
import io.openems.edge.ess.dccharger.api.EssDcCharger;
import io.openems.edge.meter.api.ElectricityMeter;

/**
 * The sources of each site total. OpenEMS leaves an empty source out of a total
 * without a sign. The table follows {@code SumImpl} and its handlers in the
 * pinned OpenEMS release: check it when the release changes.
 */
final class SiteTotals {

	static final String COMPONENT_ID = "_sum";

	enum Group {
		GRID, GENSET, PRODUCTION, MANAGED, STORAGE, CHARGER;

		boolean has(OpenemsComponent component) {
			if (component instanceof SumOptions options && !options.addToSum()) {
				return false;
			}
			return switch (this) {
			case GRID -> isMeter(component, MeterType.GRID, MeterType.GRID_GENSET);
			case GENSET -> isMeter(component, MeterType.GRID_GENSET);
			case PRODUCTION -> isMeter(component, MeterType.PRODUCTION);
			case MANAGED -> isMeter(component, MeterType.MANAGED_CONSUMPTION_METERED);
			case STORAGE -> component instanceof SymmetricEss;
			case CHARGER -> component instanceof EssDcCharger;
			};
		}

		private static boolean isMeter(OpenemsComponent component, MeterType... types) {
			return component instanceof ElectricityMeter meter && Arrays.asList(types).contains(meter.getMeterType());
		}
	}

	/**
	 * One kind of source.
	 *
	 * @param group    the assets
	 * @param channels the Channel, and the ones that OpenEMS uses if the asset does
	 *                 not have it
	 */
	record Source(Group group, List<String> channels) {
	}

	private static final Map<String, List<Source>> TOTALS = new HashMap<>();

	static {
		final var gridPower = from(GRID, "ActivePower");
		final var productionAc = from(PRODUCTION, "ActivePower");
		final var productionDc = from(CHARGER, "ActualPower");
		final var essPower = from(STORAGE, "ActivePower");
		final var essDcPower = from(STORAGE, "DcDischargePower", "ActivePower");
		final var buy = from(GRID, "ActiveProductionEnergy");
		final var sell = from(GRID, "ActiveConsumptionEnergy");
		final var productionAcEnergy = from(PRODUCTION, "ActiveProductionEnergy");
		final var productionDcEnergy = from(CHARGER, "ActualEnergy");
		final var charged = from(STORAGE, "ActiveChargeEnergy");
		final var discharged = from(STORAGE, "ActiveDischargeEnergy");

		put(List.of("GridActivePower", "GridMinActivePower", "GridMaxActivePower"), gridPower);
		put(List.of("GridGensetActivePower"), from(GENSET, "ActivePower"));
		put(List.of("GridBuyActiveEnergy"), buy);
		put(List.of("GridSellActiveEnergy"), sell);
		put(List.of("GridMode", "GridModeOffGridTime"), from(STORAGE, "GridMode"));
		put(List.of("GridModeOffGridGensetTime"), from(STORAGE, "GridMode"), from(GENSET, "ActivePower"));

		put(List.of("ProductionAcActivePower"), productionAc);
		put(List.of("ProductionDcActualPower"), productionDc);
		put(List.of("ProductionActivePower", "ProductionMaxActivePower", "UnmanagedProductionActivePower"), productionAc,
				productionDc);
		put(List.of("ProductionAcActiveEnergy"), productionAcEnergy);
		put(List.of("ProductionDcActiveEnergy"), productionDcEnergy);
		put(List.of("ProductionActiveEnergy"), productionAcEnergy, productionDcEnergy);

		put(List.of("EssSoc"), from(STORAGE, "Soc"));
		put(List.of("EssCapacity"), from(STORAGE, "Capacity"));
		put(List.of("EssMaxApparentPower"), from(STORAGE, "MaxApparentPower"));
		put(List.of("EssActivePower"), essPower);
		put(List.of("EssReactivePower"), from(STORAGE, "ReactivePower"));
		put(List.of("EssDischargePower", "EssMinDischargePower", "EssMaxDischargePower"), essDcPower);
		put(List.of("EssActiveChargeEnergy"), charged);
		put(List.of("EssActiveDischargeEnergy"), discharged);
		put(List.of("EssDcChargeEnergy"), from(STORAGE, "DcChargeEnergy", "ActiveChargeEnergy"));
		put(List.of("EssDcDischargeEnergy"), from(STORAGE, "DcDischargeEnergy", "ActiveDischargeEnergy"));

		put(List.of("ConsumptionActivePower", "ConsumptionMaxActivePower"), gridPower, productionAc, essPower);
		put(List.of("UnmanagedConsumptionActivePower"), gridPower, productionAc, essPower, from(MANAGED, "ActivePower"));
		put(List.of("ConsumptionActiveEnergy"), buy, sell, productionAcEnergy,
				from(PRODUCTION, "ActiveConsumptionEnergy"), charged, discharged);
		for (var phase : List.of("L1", "L2", "L3")) {
			final var channel = "ActivePower" + phase;
			final var grid = from(GRID, channel);
			final var production = from(PRODUCTION, channel);
			final var ess = from(STORAGE, channel, "ActivePower");
			put(List.of("GridActivePower" + phase), grid);
			put(List.of("GridGensetActivePower" + phase), from(GENSET, channel));
			put(List.of("ProductionAcActivePower" + phase), production);
			put(List.of("EssActivePower" + phase), ess);
			put(List.of("ConsumptionActivePower" + phase), grid, production, ess);
		}
		// OpenEMS calculates the energy of a flow from its power
		put(List.of("ProductionToConsumption", "ProductionToGrid", "ProductionToEss", "GridToConsumption", "GridToEss",
				"EssToConsumption", "EssToGrid").stream().flatMap(f -> Stream.of(f + "Power", f + "Energy")).toList(),
				gridPower, productionAc, productionDc, essDcPower);
	}

	private SiteTotals() {
	}

	private static Source from(Group group, String... channels) {
		return new Source(group, List.of(channels));
	}

	private static void put(List<String> totals, Source... sources) {
		totals.forEach(t -> TOTALS.put(t, List.of(sources)));
	}

	/**
	 * Gets the sources of a total.
	 *
	 * @param total the Channel-ID of the total
	 * @return the sources, or null if it is not calculated from assets
	 */
	static List<Source> sourcesOf(String total) {
		return TOTALS.get(total);
	}
}
