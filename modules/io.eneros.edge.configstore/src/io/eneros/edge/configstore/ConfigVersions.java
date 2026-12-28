package io.eneros.edge.configstore;

import java.io.IOException;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

import io.openems.common.channel.Level;
import io.openems.common.channel.PersistencePriority;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.base.GenericJsonrpcResponseSuccess;
import io.openems.common.session.Role;
import io.openems.common.types.OpenemsType;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.component.AbstractOpenemsComponent;
import io.openems.edge.common.component.ComponentManager;
import io.openems.edge.common.component.OpenemsComponent;
import io.openems.edge.common.jsonapi.ComponentJsonApi;
import io.openems.edge.common.jsonapi.EdgeGuards;
import io.openems.edge.common.jsonapi.EdgeKeys;
import io.openems.edge.common.jsonapi.JsonApiBuilder;
import io.openems.edge.common.user.User;

/**
 * Applies configuration updates as a whole, reports the active version, and
 * raises an alarm if the {@link VersionStore} or the {@link BackendGuard} is not
 * used.
 */
@Component(name = "EnerOS.ConfigVersions", immediate = true, property = "enabled=true")
public class ConfigVersions extends AbstractOpenemsComponent implements OpenemsComponent, ComponentJsonApi {

	static final String ID = "_enerosConfig";
	static final String STATUS = "enerosConfigStatus";
	static final String UPDATE = "enerosConfigUpdate";

	/** OpenEMS updates its copy of the configuration a moment after a change. */
	private static final long SETTLED_AFTER_MS = 1000;

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		ACTIVE_VERSION(Doc.of(OpenemsType.STRING) //
				.persistencePriority(PersistencePriority.HIGH) //
				.text("Identifier of the active configuration version")),
		STORE_NOT_USED(Doc.of(Level.FAULT) //
				.text("Configuration changes get no version, because the setting felix.cm.pm is missing")),
		BACKEND_NOT_BOUND(Doc.of(Level.FAULT) //
				.text("Remote changes without a version are not refused, because the Backend connection is not bound")),
		VERSIONS_NOT_RECORDED(Doc.of(Level.FAULT) //
				.text("Configuration versions cannot be recorded. Remote updates are refused"));

		private final Doc doc;

		private ChannelId(Doc doc) {
			this.doc = doc;
		}

		@Override
		public Doc doc() {
			return this.doc;
		}
	}

	private final Logger log = LoggerFactory.getLogger(ConfigVersions.class);
	private final Set<ChannelId> alarms = new HashSet<>();

	@Reference
	private ComponentManager componentManager;

	@Reference
	private ConfigurationAdmin cm;

	@Reference(cardinality = ReferenceCardinality.OPTIONAL, policyOption = ReferencePolicyOption.GREEDY)
	private VersionStore store;

	private ScheduledExecutorService timer;
	private boolean isStoreUsed;

	public ConfigVersions() {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
	}

	@Activate
	private void activate(ComponentContext context, BundleContext bundleContext) {
		super.activate(context, ID, "EnerOS configuration versions", true);
		this.isStoreUsed = this.store != null
				&& Activator.STORE_NAME.equals(bundleContext.getProperty(Activator.STORE_SETTING));
		this.timer = Executors
				.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("EnerOS.ConfigVersions").factory());
		this.timer.scheduleWithFixedDelay(this::check, 0, 10, TimeUnit.SECONDS);
		if (this.isStoreUsed) {
			this.log.info("Every configuration change gets a version. The active version is {}", this.store.active());
		}
	}

	@Override
	@Deactivate
	protected void deactivate() {
		this.timer.shutdownNow();
		super.deactivate();
	}

	// ---- alarms ----

	private void check() {
		try {
			this.setAlarm(ChannelId.STORE_NOT_USED, !this.isStoreUsed);
			this.setAlarm(ChannelId.BACKEND_NOT_BOUND, !this.isBackendBound());
			if (this.isStoreUsed) {
				this.store.retry();
				this.setAlarm(ChannelId.VERSIONS_NOT_RECORDED, this.store.fault() != null);
				this.channel(ChannelId.ACTIVE_VERSION).setNextValue(this.store.active());
			}
		} catch (IOException | InvalidSyntaxException | RuntimeException e) {
			this.log.error("The configuration versions cannot be checked: {}", e.toString());
		}
	}

	private void setAlarm(ChannelId alarm, boolean isOn) {
		this.channel(alarm).setNextValue(isOn);
		if (isOn && this.alarms.add(alarm)) {
			this.log.error("ALARM: {}", alarm.doc().getText());
		} else if (!isOn && this.alarms.remove(alarm)) {
			this.log.warn("Alarm ended: {}", alarm.doc().getText());
		}
	}

	/** A site without a Backend connection needs no binding. */
	private boolean isBackendBound() throws IOException, InvalidSyntaxException {
		if (this.cm.listConfigurations("(service.factoryPid=Controller.Api.Backend)") == null) {
			return true;
		}
		final var bound = this.find(BackendGuard.BOUND_PID);
		return bound != null && BackendGuard.TARGET.equals(bound.getProperties().get(BackendGuard.BINDING));
	}

	// ---- requests ----

	@Override
	public void buildJsonApiRoutes(JsonApiBuilder builder) {
		builder.handleRequest(STATUS, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.INSTALLER)), //
				call -> new GenericJsonrpcResponseSuccess(call.getRequest().getId(),
						this.status(call.getRequest().getParams())));
		builder.handleRequest(UPDATE, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.ADMIN)), //
				call -> new GenericJsonrpcResponseSuccess(call.getRequest().getId(),
						this.update(call.get(EdgeKeys.USER_KEY), call.getRequest().getParams())));
	}

	private VersionStore store() throws OpenemsException {
		if (!this.isStoreUsed) {
			throw new OpenemsException("EnerOS: this Edge does not record configuration versions");
		}
		return this.store;
	}

	/**
	 * Reports the active version, the versions since a given one, and the
	 * configuration. The version is read first: if a change comes in between, an
	 * update based on this answer is refused instead of overwriting that change.
	 */
	private JsonObject status(JsonObject params) throws OpenemsNamedException, InterruptedException {
		final var store = this.store();
		for (var i = 0; i < 5 && store.ageOfLastChange() < SETTLED_AFTER_MS; i++) {
			Thread.sleep(SETTLED_AFTER_MS);
		}
		final var result = new JsonObject();
		store.addVersionsSince(result, params.has("since") ? params.get("since").getAsString() : null);
		// The Edge access module hides the secrets
		result.add("components", this.componentManager.getEdgeConfig().toJson().get("components"));
		return result;
	}

	private JsonObject update(User user, JsonObject params) throws Exception {
		final var store = this.store();
		final var request = UpdateRequest.from(params);
		final var begin = store.begin(request.id(), user.getId() + ": " + user.getName(), request.basedOn(),
				Origin.REMOTE.get() ? Origin.REMOTE_UPDATE : Origin.ON_SITE);
		final var result = begin.update() == null ? begin.result() : this.apply(store, user, request);
		store.addVersionsSince(result, request.basedOn());
		this.channel(ChannelId.ACTIVE_VERSION).setNextValue(store.active());
		return result;
	}

	private JsonObject apply(VersionStore store, User user, UpdateRequest request) {
		String reason = null;
		try {
			final var config = this.componentManager.getEdgeConfig();
			for (var step : request.steps(new UpdateRequest.Existing(config.getComponents().keySet(),
					config.getFactories()::containsKey))) {
				if (store.isOvertaken()) {
					break;
				}
				step.apply(this.componentManager, user);
			}
			final var result = store.commit();
			if (result != null) {
				return result;
			}
		} catch (Exception e) {
			reason = e.getMessage() == null ? e.toString() : e.getMessage();
		}
		for (var file : store.toUndo()) {
			try {
				this.undo(file.getKey(), file.getValue());
			} catch (IOException | InvalidSyntaxException | RuntimeException e) {
				this.log.error("The change of {} cannot be undone: {}", file.getKey(), e.toString());
			}
		}
		return store.cancel(reason);
	}

	private void undo(String pid, Dictionary<String, Object> before) throws IOException, InvalidSyntaxException {
		final var now = this.find(pid);
		if (before == null) {
			if (now != null) {
				now.delete();
			}
			return;
		}
		final var properties = new Hashtable<String, Object>();
		Collections.list(before.keys()).stream().filter(k -> !k.startsWith("service."))
				.forEach(k -> properties.put(k, before.get(k)));
		if (now != null) {
			now.update(properties);
		} else if (before.get("service.factoryPid") instanceof String factory) {
			this.cm.createFactoryConfiguration(factory, null).update(properties);
		} else {
			this.cm.getConfiguration(pid, null).update(properties);
		}
	}

	private Configuration find(String pid) throws IOException, InvalidSyntaxException {
		final var found = this.cm.listConfigurations("(service.pid=" + pid.replaceAll("([\\\\*()])", "\\\\$1") + ")");
		return found == null ? null : found[0];
	}

	@Override
	public String debugLog() {
		return this.isStoreUsed ? "Version:" + this.store.active() : "no versions";
	}
}
