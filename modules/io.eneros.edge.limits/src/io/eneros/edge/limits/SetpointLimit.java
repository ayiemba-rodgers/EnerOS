package io.eneros.edge.limits;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.Designate;

import io.openems.edge.common.component.OpenemsComponent;

/** The range of a setpoint. */
@Designate(ocd = SetpointConfig.class, factory = true)
@Component(name = "EnerOS.Limit.Setpoint", immediate = true, configurationPolicy = ConfigurationPolicy.REQUIRE, service = {
		OpenemsComponent.class, Limit.class })
public class SetpointLimit extends AbstractLimit implements Limit.OfSetpoint {

	private volatile Values values;

	@Activate
	void activate(ComponentContext context, SetpointConfig config) {
		this.values = read(config);
		super.activate(context, config.id(), config.alias(), config.enabled());
	}

	@Modified
	void modified(ComponentContext context, SetpointConfig config) {
		this.values = read(config);
		super.modified(context, config.id(), config.alias(), config.enabled());
	}

	@Override
	@Deactivate
	protected void deactivate() {
		super.deactivate();
	}

	private static Values read(SetpointConfig config) {
		return new Values(Address.of(config.channel()), config.lowerLimit(), config.upperLimit());
	}

	@Override
	public Values values() {
		return this.values;
	}
}
