package io.eneros.edge.limits;

import org.osgi.service.component.ComponentContext;

import io.eneros.edge.limits.api.LimitState;
import io.openems.common.channel.Level;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;

/**
 * Holds the settings of a limit and shows its state. {@link LimitCheck} enforces
 * it. A change of the settings does not restart it, so that the limit has no gap.
 */
abstract class AbstractLimit extends AbstractOpenemsComponent implements OpenemsComponent {

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		LIMIT_STATE(Doc.of(LimitState.values()) //
				.text("What the hardware limit does with the asset")),
		TRIPPED(Doc.of(Level.FAULT) //
				.text("The asset has tripped. Reset it on the device, then release it")),
		TARGET_MISSING(Doc.of(Level.WARNING) //
				.text("The asset or Channel of this limit does not exist or does not run"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	AbstractLimit() {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
	}

	@Override
	protected void activate(ComponentContext context, String id, String alias, boolean enabled) {
		super.activate(context, id, alias, enabled);
	}

	public void show(LimitState state, boolean isTargetMissing) {
		this.channel(ChannelId.LIMIT_STATE).setNextValue(state);
		this.channel(ChannelId.TRIPPED).setNextValue(state == LimitState.TRIPPED);
		this.channel(ChannelId.TARGET_MISSING).setNextValue(isTargetMissing);
	}

	@Override
	public String debugLog() {
		return this.channel(ChannelId.LIMIT_STATE).value().asOptionString();
	}
}
