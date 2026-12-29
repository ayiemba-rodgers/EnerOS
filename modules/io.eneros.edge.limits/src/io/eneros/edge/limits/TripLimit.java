package io.eneros.edge.limits;

import java.util.Arrays;
import java.util.stream.Collectors;

import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.Designate;

import io.openems.edge.common.component.OpenemsComponent;

/** The behaviour of an asset after a trip. */
@Designate(ocd = TripConfig.class, factory = true)
@Component(name = "EnerOS.Limit.Trip", immediate = true, configurationPolicy = ConfigurationPolicy.REQUIRE, service = {
		OpenemsComponent.class, Limit.class })
public class TripLimit extends AbstractLimit implements Limit.OfTrip {

	private volatile Values values;

	@Activate
	void activate(ComponentContext context, TripConfig config) {
		this.values = read(config);
		super.activate(context, config.id(), config.alias(), config.enabled());
	}

	@Modified
	void modified(ComponentContext context, TripConfig config) {
		this.values = read(config);
		super.modified(context, config.id(), config.alias(), config.enabled());
	}

	@Override
	@Deactivate
	protected void deactivate() {
		super.deactivate();
	}

	private static Values read(TripConfig config) {
		return new Values(Address.of(config.tripChannels()), Address.of(config.blockedChannels()),
				Arrays.stream(config.ess_ids()).filter(id -> !id.isBlank()).collect(Collectors.toUnmodifiableSet()));
	}

	@Override
	public Values values() {
		return this.values;
	}
}
