package io.eneros.edge.log;

import java.util.Collection;
import java.util.List;

import org.osgi.service.component.ComponentContext;

import io.openems.edge.common.channel.Channel;
import io.openems.edge.common.component.OpenemsComponent;

/** A Component with one given Channel. */
record EdgeLogTestComponent(String id, Channel<?> channel) implements OpenemsComponent {

	@Override
	public String alias() {
		return this.id;
	}

	@Override
	public boolean isEnabled() {
		return true;
	}

	@Override
	public ComponentContext getComponentContext() {
		return null;
	}

	@Override
	@Deprecated
	public Channel<?> _channel(String channelName) {
		return this.channel;
	}

	@Override
	public Collection<Channel<?>> channels() {
		return List.of(this.channel);
	}
}
