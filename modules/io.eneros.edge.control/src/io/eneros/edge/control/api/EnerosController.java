package io.eneros.edge.control.api;

import org.osgi.service.component.ComponentContext;

import io.eneros.edge.limits.api.LimitState;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.controller.api.Controller;

/**
 * The base of every EnerOS Controller. It holds the mode, shows the state, and
 * submits the requests. A Controller only calculates: it never writes a setpoint
 * itself. See the Detailed Design Document, section 7.1.
 */
public abstract class EnerosController extends AbstractOpenemsComponent
		implements Controller, OpenemsComponent, Requester {

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		MODE(Doc.of(ModeState.values()) //
				.text("How the Controller is set to operate")),
		ACTIVE(Doc.of(OpenemsType.BOOLEAN) //
				.text("The Controller sets the effective setpoint of at least one asset")),
		PRIORITY(Doc.of(OpenemsType.INTEGER) //
				.text("The place in the order. 1 is the highest, 0 is not in the order")),
		REQUEST(Doc.of(OpenemsType.STRING) //
				.text("What the Controller requests")),
		OVERRIDDEN_BY(Doc.of(OpenemsType.STRING) //
				.text("The Controllers that overrode the request")),
		LIMIT_STATE(Doc.of(LimitState.values()) //
				.text("What the hardware limits did with the request")),
		REASON(Doc.of(OpenemsType.STRING) //
				.text("Why the Controller requests this"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private volatile Mode mode = Mode.OFF;

	/**
	 * Creates the Controller.
	 *
	 * @param channelIds its own Channels
	 */
	protected EnerosController(io.openems.edge.common.channel.ChannelId... channelIds) {
		super(OpenemsComponent.ChannelId.values(), Controller.ChannelId.values(), ChannelId.values(), channelIds);
	}

	protected void activate(ComponentContext context, String id, String alias, boolean enabled, Mode mode) {
		super.activate(context, id, alias, enabled);
		this.setMode(mode);
	}

	protected void modified(ComponentContext context, String id, String alias, boolean enabled, Mode mode) {
		super.modified(context, id, alias, enabled);
		this.setMode(mode);
	}

	private void setMode(Mode mode) {
		this.mode = mode;
		this.channel(ChannelId.MODE).setNextValue(mode.state);
	}

	/**
	 * Gets the service that takes the requests.
	 *
	 * @return the service
	 */
	protected abstract SetpointRequests setpointRequests();

	/**
	 * Calculates the requests of this control cycle in automatic mode.
	 *
	 * @return the decision
	 * @throws OpenemsNamedException if a value that is needed is missing
	 */
	protected abstract Decision automatic() throws OpenemsNamedException;

	/**
	 * Gets the fixed requests of the settings for the manual mode.
	 *
	 * @return the decision
	 * @throws OpenemsNamedException if a setting is missing
	 */
	protected abstract Decision manual() throws OpenemsNamedException;

	/** Nothing is submitted if the calculation fails, so the next Controller counts. */
	@Override
	public final void run() throws OpenemsNamedException {
		try {
			final var decision = switch (this.mode) {
			case AUTOMATIC -> this.automatic();
			case MANUAL -> this.manual();
			case OFF -> Decision.none("The Controller is off");
			};
			this.setpointRequests().submit(this, decision.requests());
			this.explain(String.join(", ", decision.requests().stream().map(Request::toString).toList()),
					decision.reason());
		} catch (OpenemsNamedException | RuntimeException e) {
			this.explain("", "The Controller fails: " + e.getMessage());
			throw e;
		}
	}

	private void explain(String request, String reason) {
		this.channel(ChannelId.REQUEST).setNextValue(request);
		this.channel(ChannelId.REASON).setNextValue(reason);
	}

	@Override
	public void show(Outcome outcome) {
		this.channel(ChannelId.ACTIVE).setNextValue(outcome.isActive());
		this.channel(ChannelId.PRIORITY).setNextValue(outcome.priority());
		this.channel(ChannelId.LIMIT_STATE).setNextValue(outcome.limitState());
		this.channel(ChannelId.OVERRIDDEN_BY).setNextValue(outcome.overriddenBy());
		if (outcome.priority() == 0) {
			this.explain("", "The Controller is not in the order of the Scheduler");
		}
	}

	@Override
	public String debugLog() {
		return this.mode + (Boolean.TRUE.equals(this.channel(ChannelId.ACTIVE).value().get()) ? "|Active" : "");
	}
}
