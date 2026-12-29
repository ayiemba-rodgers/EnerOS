package io.eneros.edge.limits;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.Designate;

import io.openems.edge.common.component.OpenemsComponent;

/** The hardware limits of a battery. */
@Designate(ocd = BatteryConfig.class, factory = true)
@Component(name = "EnerOS.Limit.Battery", immediate = true, configurationPolicy = ConfigurationPolicy.REQUIRE, service = {
		OpenemsComponent.class, Limit.class })
public class BatteryLimit extends AbstractLimit implements Limit.OfBattery {

	private volatile Values values;

	@Activate
	void activate(ComponentContext context, BatteryConfig config) {
		this.values = read(config);
		super.activate(context, config.id(), config.alias(), config.enabled());
	}

	@Modified
	void modified(ComponentContext context, BatteryConfig config) {
		this.values = read(config);
		super.modified(context, config.id(), config.alias(), config.enabled());
	}

	@Override
	@Deactivate
	protected void deactivate() {
		super.deactivate();
	}

	private static Values read(BatteryConfig config) {
		return new Values(config.ess_id(), Math.max(0, config.maxChargePower()),
				Math.max(0, config.maxDischargePower()), config.minSoc(), config.maxSoc());
	}

	@Override
	public Values values() {
		return this.values;
	}
}
