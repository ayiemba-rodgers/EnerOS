package io.eneros.edge.configstore;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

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

import io.openems.common.OpenemsConstants;
import io.openems.common.channel.Level;
import io.openems.common.channel.PersistencePriority;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.base.GenericJsonrpcResponseSuccess;
import io.openems.common.session.Role;
import io.openems.common.types.OpenemsType;
import io.openems.common.utils.JsonUtils;
import io.openems.edge.common.channel.Doc;
import io.openems.edge.common.channel.WriteChannel;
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
	static final String EXPORT = "enerosExportSnapshot";
	static final String MAKE_TEMPLATE = "enerosMakeTemplate";
	static final String LOAD_TEMPLATE = "enerosLoadTemplate";
	static final String RESTORE = "enerosRestoreSnapshot";
	static final String ENTER_SECRETS = "enerosEnterSecrets";
	static final String RELEASE = "enerosReleaseControllers";

	/** OpenEMS updates its copy of the configuration a moment after a change. */
	private static final long SETTLED_AFTER_MS = 1000;
	/** Until then, some components and their types can still be missing. */
	private static final long STARTED_AFTER_NS = TimeUnit.SECONDS.toNanos(60);

	public enum ChannelId implements io.openems.edge.common.channel.ChannelId {
		ACTIVE_VERSION(Doc.of(OpenemsType.STRING) //
				.persistencePriority(PersistencePriority.HIGH) //
				.text("Identifier of the active configuration version")),
		STORE_NOT_USED(Doc.of(Level.FAULT) //
				.text("Configuration changes get no version, because the setting felix.cm.pm is missing")),
		BACKEND_NOT_BOUND(Doc.of(Level.FAULT) //
				.text("Remote changes without a version are not refused, because the Backend connection is not bound")),
		VERSIONS_NOT_RECORDED(Doc.of(Level.FAULT) //
				.text("Configuration versions cannot be recorded. Remote updates are refused")),
		RESTORE_NOT_FINISHED(Doc.of(Level.WARNING) //
				.text("Controllers are off or secrets are missing after a restored configuration")),
		CONFIGURATION_NOT_VALID(Doc.of(Level.WARNING) //
				.text("The configuration holds settings that are not valid"));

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
	private long activatedAt;
	/** The faults that the last check found, or null before the first check. */
	private volatile Set<Validation.Fault> faults;

	public ConfigVersions() {
		super(OpenemsComponent.ChannelId.values(), ChannelId.values());
	}

	@Activate
	private void activate(ComponentContext context, BundleContext bundleContext) {
		super.activate(context, ID, "EnerOS configuration versions", true);
		this.isStoreUsed = this.store != null
				&& Activator.STORE_NAME.equals(bundleContext.getProperty(Activator.STORE_SETTING));
		this.activatedAt = System.nanoTime();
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
				this.setAlarm(ChannelId.RESTORE_NOT_FINISHED, this.store.unfinishedRestore() != null);
				this.channel(ChannelId.ACTIVE_VERSION).setNextValue(this.store.active());
				this.checkFaults();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt(); // Edge stops
		} catch (IOException | InvalidSyntaxException | RuntimeException e) {
			this.log.error("The configuration versions cannot be checked: {}", e.toString());
		}
	}

	/** A change on site is applied even if it is not valid. This alarm shows it. */
	private void checkFaults() throws IOException, InterruptedException {
		if (this.store.fault() != null || System.nanoTime() - this.activatedAt < STARTED_AFTER_NS) {
			return;
		}
		final var now = Validation.of(this.store.read().files(), this.types(), this.site);
		if (!now.isEmpty() && !now.equals(this.faults)) {
			this.log.warn("The configuration is not valid: {}", now);
		}
		this.faults = now;
		this.setAlarm(ChannelId.CONFIGURATION_NOT_VALID, !now.isEmpty());
	}

	private final Validation.Site site = new Validation.Site() {
		@Override
		public ZoneId timezone() {
			return ZoneId.systemDefault();
		}

		@Override
		public boolean isBuiltIn(String componentId) {
			return componentId.startsWith("_") && this.find(componentId) != null;
		}

		@Override
		public Set<String> channelsOf(String componentId, String type) {
			final var component = this.find(componentId);
			// A component without a file has no known type
			return component == null || type != null && !type.equals(component.serviceFactoryPid()) ? null
					: component.channels().stream().map(c -> c.channelId().id()).collect(Collectors.toSet());
		}

		@Override
		public Set<String> writableChannelsOf(String componentId, String type) {
			final var component = this.find(componentId);
			return component == null || type != null && !type.equals(component.serviceFactoryPid()) ? Set.of()
					: component.channels().stream().filter(WriteChannel.class::isInstance).map(c -> c.channelId().id())
							.collect(Collectors.toSet());
		}

		private OpenemsComponent find(String componentId) {
			return ConfigVersions.this.componentManager.getEnabledComponents().stream()
					.filter(c -> componentId.equals(c.id())).findFirst().orElse(null);
		}
	};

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
		builder.handleRequest(EXPORT, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.INSTALLER)), //
				call -> new GenericJsonrpcResponseSuccess(call.getRequest().getId(),
						this.export(call.get(EdgeKeys.USER_KEY))));
		builder.handleRequest(MAKE_TEMPLATE, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.INSTALLER)), //
				call -> new GenericJsonrpcResponseSuccess(call.getRequest().getId(),
						this.makeTemplate(call.get(EdgeKeys.USER_KEY), call.getRequest().getParams())));
		this.handlePlan(builder, RESTORE, Origin.RESTORED_SNAPSHOT, (params, content) -> {
			final var types = this.types();
			return Plan.restore(Snapshot.from(JsonUtils.getAsJsonObject(params, "snapshot"), types), content.files(),
					types);
		});
		this.handlePlan(builder, LOAD_TEMPLATE, Origin.LOADED_TEMPLATE, (params, content) -> {
			final var types = this.types();
			return Plan.load(Template.fill(JsonUtils.getAsJsonObject(params, "template"),
					JsonUtils.getAsJsonArray(params, "values"), types), content.files(), types);
		});
		this.handlePlan(builder, ENTER_SECRETS, null, (params, content) -> Plan
				.enterSecrets(JsonUtils.getAsJsonArray(params, "secrets"), content.pending(), content.files()));
		this.handlePlan(builder, RELEASE, null,
				(params, content) -> Plan.release(content.pending(), content.files()));
	}

	private interface Planner {
		Plan plan(JsonObject params, VersionStore.Content content) throws OpenemsNamedException;
	}

	/** Adds a request that changes several files as one version. */
	private void handlePlan(JsonApiBuilder builder, String method, Origin origin, Planner planner) {
		builder.handleRequest(method, //
				endpoint -> endpoint.setGuards(EdgeGuards.roleIsAtleast(Role.ADMIN)), //
				call -> {
					final var user = call.get(EdgeKeys.USER_KEY);
					final var params = call.getRequest().getParams();
					return new GenericJsonrpcResponseSuccess(call.getRequest().getId(),
							this.change(user, UpdateRequest.id(params), JsonUtils.getAsString(params, "basedOn"), origin,
									store -> {
										final var content = store.read();
										final var plan = planner.plan(params, content);
										Validation.refuseNew(content.files(), plan.after(content.files()), this.types(),
												this.site);
										store.setPending(plan.pending());
										for (var write : plan.writes()) {
											if (store.isOvertaken()) {
												break;
											}
											this.write(user, write);
										}
									}));
				});
	}

	private ComponentTypes types() {
		return ComponentTypes.of(this.componentManager.getEdgeConfig().getFactories());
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
	private JsonObject status(JsonObject params) throws OpenemsNamedException, IOException, InterruptedException {
		final var store = this.store();
		for (var i = 0; i < 5 && store.ageOfLastChange() < SETTLED_AFTER_MS; i++) {
			Thread.sleep(SETTLED_AFTER_MS);
		}
		final var result = new JsonObject();
		store.addVersionsSince(result, params.has("since") ? params.get("since").getAsString() : null);
		// The Edge access module hides the secrets
		result.add("components", this.componentManager.getEdgeConfig().toJson().get("components"));
		final var unfinished = store.unfinishedRestore();
		if (unfinished != null) {
			result.add("unfinishedRestore", unfinished);
		}
		this.checkFaults();
		final var faults = this.faults;
		if (faults != null) {
			result.add("faults", Validation.toJson(faults));
		}
		result.addProperty("faultsKnown", faults != null); // if false, Backend asks again
		return result;
	}

	private JsonObject export(User user) throws OpenemsNamedException, IOException, InterruptedException {
		final var result = new JsonObject();
		result.add("snapshot", signed(user, this.snapshot().toJson()));
		return result;
	}

	private JsonObject makeTemplate(User user, JsonObject params)
			throws OpenemsNamedException, IOException, InterruptedException {
		final var result = new JsonObject();
		result.add("template", signed(user, Template.make(this.snapshot(), this.types(), params)));
		return result;
	}

	private static JsonObject signed(User user, JsonObject export) {
		export.addProperty("exportedAt", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
		export.addProperty("exportedBy", user.getId() + ": " + user.getName());
		return export;
	}

	private Snapshot snapshot() throws OpenemsNamedException, IOException, InterruptedException {
		final var content = this.store().read();
		if (!content.pending().open(content.files()).isEmpty()) {
			throw new OpenemsException("The export is blocked, because a restore is not finished. "
					+ "Enter the missing secrets and release the Controllers first");
		}
		return Snapshot.of(content.version(), content.files(), this.types());
	}

	private JsonObject update(User user, JsonObject params) throws Exception {
		final var request = UpdateRequest.from(params);
		return this.change(user, request.id(), request.basedOn(), null, store -> {
			final var config = this.componentManager.getEdgeConfig();
			final var steps = request.steps(
					new UpdateRequest.Existing(config.getComponents().keySet(), config.getFactories()::containsKey));
			final var files = store.read().files();
			Validation.refuseNew(files,
					request.after(files, id -> config.getComponent(id).map(c -> c.getFactoryId()).orElse(null)),
					this.types(), this.site);
			for (var step : steps) {
				if (store.isOvertaken()) {
					break;
				}
				step.apply(this.componentManager, user);
			}
		});
	}

	private interface Changes {
		void apply(VersionStore store) throws Exception;
	}

	/** Makes changes as one version, or none of them. */
	private JsonObject change(User user, String id, String basedOn, Origin origin, Changes changes) throws Exception {
		final var store = this.store();
		final var begin = store.begin(id, user.getId() + ": " + user.getName(), basedOn,
				origin != null ? origin : Origin.REMOTE.get() ? Origin.REMOTE_UPDATE : Origin.ON_SITE);
		final var result = begin.update() == null ? begin.result() : this.apply(store, changes);
		store.addVersionsSince(result, basedOn);
		final var unfinished = store.unfinishedRestore();
		if (unfinished != null) {
			result.add("unfinishedRestore", unfinished);
		}
		this.channel(ChannelId.ACTIVE_VERSION).setNextValue(store.active());
		return result;
	}

	private void write(User user, Plan.Write write) throws IOException, InvalidSyntaxException {
		final var existing = write.pid() == null ? null : this.find(write.pid());
		if (write.properties() == null) {
			if (existing != null) {
				existing.delete();
			}
			return;
		}
		write.properties().put(OpenemsConstants.PROPERTY_LAST_CHANGE_BY, user.getId() + ": " + user.getName());
		write.properties().put(OpenemsConstants.PROPERTY_LAST_CHANGE_AT,
				LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString());
		if (existing != null) {
			existing.update(write.properties());
		} else if (write.pid() == null) {
			this.cm.createFactoryConfiguration(write.type(), null).update(write.properties());
		} else {
			this.cm.getConfiguration(write.pid(), null).update(write.properties());
		}
	}

	private JsonObject apply(VersionStore store, Changes changes) {
		String reason = null;
		try {
			changes.apply(store);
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
