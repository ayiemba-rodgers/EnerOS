package io.eneros.backend.directory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventAdmin;
import org.osgi.service.event.EventHandler;
import org.osgi.service.event.propertytypes.EventTopics;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;

import io.eneros.backend.directory.api.ConfigSecrets;
import io.eneros.backend.directory.api.Directory;
import io.eneros.backend.directory.api.EdgeAccess;
import io.eneros.backend.directory.api.EnerosRole;
import io.eneros.backend.directory.api.Site;
import io.openems.backend.common.alerting.OfflineEdgeAlertingSetting;
import io.openems.backend.common.alerting.SumStateAlertingSetting;
import io.openems.backend.common.alerting.UserAlertingSettings;
import io.openems.backend.common.edge.EdgeManager;
import io.openems.backend.common.edge.jsonrpc.UpdateMetadataCache;
import io.openems.backend.common.metadata.AbstractMetadata;
import io.openems.backend.common.metadata.Edge;
import io.openems.backend.common.metadata.EdgeHandler;
import io.openems.backend.common.metadata.Metadata;
import io.openems.backend.common.metadata.MetadataUtils;
import io.openems.backend.common.metadata.SimpleEdgeHandler;
import io.openems.backend.common.metadata.User;
import io.openems.common.channel.Level;
import io.openems.common.event.EventBuilder;
import io.openems.common.event.EventReader;
import io.openems.common.exceptions.OpenemsError;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.jsonrpc.request.GetEdgesRequest.PaginationOptions;
import io.openems.common.jsonrpc.response.GetEdgesResponse.EdgeMetadata;
import io.openems.common.session.Language;
import io.openems.common.session.Role;
import io.openems.common.types.EdgeConfig;

/**
 * The EnerOS directory: provides {@link Directory} to EnerOS modules,
 * {@link EdgeAccess} to the Edge gate, and {@link Metadata} to OpenEMS. See the Security and Access Control Plan,
 * sections 7.4 and 8.4.
 *
 * <p>
 * The handling of a changed Edge configuration follows Metadata.File of OpenEMS
 * 2026.12.0 (EPL-2.0, copyright of its owners).
 */
@Designate(ocd = Config.class, factory = false)
@Component(//
		name = "EnerOS.Directory", //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		immediate = true, //
		service = { Metadata.class, Directory.class, EdgeAccess.class, EventHandler.class }, //
		property = { //
				DirectoryImpl.MARKER + "=true", //
				"service.ranking:Integer=1000" //
		})
@EventTopics({ //
		Edge.Events.ON_SET_CONFIG //
})
public final class DirectoryImpl extends AbstractMetadata implements Metadata, Directory, EdgeAccess, EventHandler {

	/** OpenEMS parts are bound to this module by {@code metadata.target=(eneros.directory=true)}. */
	static final String MARKER = "eneros.directory";

	private final Logger log = LoggerFactory.getLogger(DirectoryImpl.class);
	private final SimpleEdgeHandler edgeHandler = new SimpleEdgeHandler();
	/** Edge-ID to the state of the Edge that OpenEMS keeps while Backend runs. */
	private final Map<String, Edge> edges = new ConcurrentHashMap<>();
	/** Edge-ID to the key that the Edge listener accepts. New at every start, never stored. */
	private final Map<String, String> internalKeys = new ConcurrentHashMap<>();
	/** User-ID to language, until the next start. */
	private final Map<String, Language> languages = new ConcurrentHashMap<>();
	private final List<Runnable> changeCallbacks = new CopyOnWriteArrayList<>();
	private final List<Consumer<Refusal>> refusalCallbacks = new CopyOnWriteArrayList<>();
	private final List<Consumer<String>> keyCallbacks = new CopyOnWriteArrayList<>();

	private final BundleContext context;
	private final EventAdmin eventAdmin;
	private final OpenemsParts parts;
	private final DirectoryStore store;
	private final URI listenerUri;
	private final ListenerLink link;

	@Activate
	public DirectoryImpl(BundleContext context, Config config, @Reference EventAdmin eventAdmin,
			@Reference ServiceComponentRuntime runtime) throws IOException {
		super("EnerOS.Directory");
		this.context = context;
		this.eventAdmin = eventAdmin;
		final var folder = folder(config.path());
		try {
			this.store = new DirectoryStore(folder);
		} catch (IOException e) {
			this.log.error("The directory cannot be read. No user and no Edge gets access: {}", e.getMessage());
			throw e;
		}
		FirstAdministrator.apply(folder, this.store);
		this.parts = new OpenemsParts(runtime);
		this.store.getSites().forEach(this::addEdge);
		this.listenerUri = URI.create(config.listenerUri());
		this.link = new ListenerLink(this.listenerUri, this.internalKey(ListenerLink.ID),
				this::generateUpdateMetadataCacheNotification, this::sendToListener);
		this.log.info("Directory with {} site(s) in {}", this.edges.size(), folder);
		this.setInitialized();
	}

	@Deactivate
	void deactivate() {
		this.link.close();
		this.parts.close();
	}

	private static Path folder(String path) throws IOException {
		if (!path.isBlank()) {
			return Path.of(path);
		}
		final var data = System.getProperty("openems.data.dir");
		if (data == null || data.isBlank()) {
			throw new IOException("No folder is set for the EnerOS directory");
		}
		return Path.of(data, "eneros", "directory");
	}

	/** OpenEMS parts without a binding setting could use another provider, so none may run. */
	@Reference(//
			target = "(!(" + MARKER + "=true))", //
			cardinality = ReferenceCardinality.MULTIPLE, //
			policy = ReferencePolicy.DYNAMIC)
	void addOtherMetadata(ServiceReference<Metadata> other) {
		this.parts.stopProvider(other);
	}

	void removeOtherMetadata(ServiceReference<Metadata> other) {
		// nothing to do
	}

	private String internalKey(String edgeId) {
		return this.internalKeys.computeIfAbsent(edgeId, _ -> {
			final var bytes = new byte[32];
			new SecureRandom().nextBytes(bytes);
			return HexFormat.of().formatHex(bytes);
		});
	}

	/** EdgeManager needs this module to start, so it is looked up only when it is used. */
	private boolean sendToListener(UpdateMetadataCache.Notification list) {
		final var ref = this.context.getServiceReference(EdgeManager.class);
		final var manager = ref == null ? null : this.context.getService(ref);
		return manager != null && manager.send(ListenerLink.ID, list);
	}

	private void addEdge(Site site) {
		this.internalKey(site.edgeId());
		this.edges.computeIfAbsent(site.edgeId(), id -> new Edge(this, id, site.name(), null, null, null));
	}

	/*
	 * Directory
	 */

	@Override
	public List<Site> getSites() {
		return this.store.getSites();
	}

	@Override
	public Set<EnerosRole> getRoles(String userId, String edgeId) {
		return this.store.getRoles(userId, edgeId);
	}

	@Override
	public Optional<Access> getAccess(String edgeId) {
		return this.store.getAccess(edgeId);
	}

	@Override
	public List<Change> getChanges(long afterRevision) throws OpenemsException {
		return this.store.getChanges(afterRevision);
	}

	@Override
	public Runnable onChange(Runnable callback) {
		this.changeCallbacks.add(callback);
		return () -> this.changeCallbacks.remove(callback);
	}

	private void changed() {
		for (var callback : this.changeCallbacks) {
			try {
				callback.run();
			} catch (RuntimeException e) {
				// The change is stored, so the caller must not see it as failed
				this.log.error("A change of the directory was not passed on: {}", e.toString());
			}
		}
	}

	@Override
	public Runnable onRefusal(Consumer<Refusal> callback) {
		this.refusalCallbacks.add(callback);
		return () -> this.refusalCallbacks.remove(callback);
	}

	private void reportRefusal(User user, String edgeId, String request) {
		final var refusal = new Refusal(user.getUserId(), edgeId, request,
				edgeId != null && !this.getRoles(user.getUserId(), edgeId).isEmpty());
		for (var callback : this.refusalCallbacks) {
			try {
				callback.accept(refusal);
			} catch (RuntimeException e) {
				// The request is refused in any case
				this.log.error("A refused request was not passed on: {}", e.toString());
			}
		}
	}

	@Override
	public boolean isPlatformAdministrator(String userId) {
		return this.store.isPlatformAdministrator(userId);
	}

	@Override
	public Optional<String> getEdgeIdForKey(String key) {
		return this.store.getEdgeIdForKey(key);
	}

	@Override
	public void addSite(String actor, Site site, String administrator) throws OpenemsException {
		this.store.addSite(actor, site, administrator);
		this.addEdge(site);
		this.link.listChanged();
		this.changed();
	}

	@Override
	public String issueKey(String actor, String edgeId) throws OpenemsException {
		final var key = this.store.issueKey(actor, edgeId);
		this.keyChanged(edgeId);
		this.changed();
		return key;
	}

	@Override
	public void revokeKey(String actor, String edgeId) throws OpenemsException {
		this.store.revokeKey(actor, edgeId);
		this.keyChanged(edgeId);
		this.changed();
	}

	@Override
	public void addRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException {
		this.store.addRole(actor, userId, edgeId, role);
		this.changed();
	}

	@Override
	public void removeRole(String actor, String userId, String edgeId, EnerosRole role) throws OpenemsException {
		this.store.removeRole(actor, userId, edgeId, role);
		// OpenEMS checks the role only when a subscription starts, and then keeps sending
		this.parts.restartUiConnection();
		this.changed();
	}

	/*
	 * EdgeAccess
	 */

	@Override
	public URI getListenerUri() {
		return this.listenerUri;
	}

	@Override
	public Optional<String> getListenerKey(String edgeId) {
		// Only for a registered Edge, so never for the link of this module
		return this.getEdge(edgeId).map(edge -> this.internalKey(edge.getId()));
	}

	@Override
	public Runnable onKeyChange(Consumer<String> callback) {
		this.keyCallbacks.add(callback);
		return () -> this.keyCallbacks.remove(callback);
	}

	private void keyChanged(String edgeId) {
		for (var callback : this.keyCallbacks) {
			try {
				callback.accept(edgeId);
			} catch (RuntimeException e) {
				// The change is stored, so the caller must not see it as failed
				this.log.error("The connections of [{}] may still be open: {}", edgeId, e.toString());
			}
		}
	}

	/*
	 * Metadata: Edges
	 */

	@Override
	public UpdateMetadataCache.Notification generateUpdateMetadataCacheNotification() {
		// Every registered Edge, also one without a valid key
		return new UpdateMetadataCache.Notification(this.internalKeys.entrySet().stream()
				.collect(Collectors.toUnmodifiableMap(Map.Entry::getValue, Map.Entry::getKey)));
	}

	@Override
	public Optional<String> getEdgeIdForApikey(String apikey) {
		return this.getEdgeIdForKey(apikey);
	}

	@Override
	public Optional<Edge> getEdge(String edgeId) {
		return Optional.ofNullable(edgeId).map(this.edges::get);
	}

	@Override
	public Optional<Edge> getEdgeBySetupPassword(String setupPassword) {
		return Optional.empty();
	}

	@Override
	public Collection<Edge> getAllOfflineEdges() {
		return this.edges.values().stream().filter(Edge::isOffline).toList();
	}

	@Override
	public Optional<Level> getSumState(String edgeId) {
		return this.getEdge(edgeId).map(Edge::getSumState);
	}

	@Override
	public Optional<String> getSerialNumberForEdge(Edge edge) {
		return Optional.empty();
	}

	@Override
	public Optional<String> getEmsTypeForEdge(String edgeId) {
		return Optional.empty();
	}

	@Override
	public EdgeHandler edge() {
		return this.edgeHandler;
	}

	@Override
	public EventAdmin getEventAdmin() {
		return this.eventAdmin;
	}

	@Override
	public void handleEvent(Event event) {
		if (Edge.Events.ON_SET_CONFIG.equals(event.getTopic())) {
			final var reader = new EventReader(event);
			// OpenEMS sends this event before it passes the same object on to the UI
			ConfigSecrets.hide((EdgeConfig) reader.getProperty(Edge.Events.OnSetConfig.CONFIG));
			this.edgeHandler.setEdgeConfigFromEvent(reader, (edge, oldConfig, newConfig) -> //
			EventBuilder.from(this.eventAdmin, Edge.Events.ON_UPDATE_CONFIG) //
					.addArg(Edge.Events.OnUpdateConfig.EDGE_ID, edge.getId()) //
					.addArg(Edge.Events.OnUpdateConfig.OLD_CONFIG, oldConfig) //
					.addArg(Edge.Events.OnUpdateConfig.NEW_CONFIG, newConfig) //
					.send());
		}
	}

	/*
	 * Metadata: users. Keycloak has already checked who the user is.
	 */

	@Override
	public Optional<User> getUser(String userId) {
		if (userId == null || userId.isBlank()) {
			return Optional.empty();
		}
		final var hasMultipleSites = this.edges.keySet().stream() //
				.filter(edgeId -> !this.getRoles(userId, edgeId).isEmpty()) //
				.limit(2).count() > 1;
		// The global role gives no access to a site, so everyone has the lowest one
		return Optional.of(new User(userId, userId, null, this.languages.getOrDefault(userId, Language.EN), Role.GUEST,
				hasMultipleSites, new JsonObject()));
	}

	@Override
	public CompletableFuture<User> getUserByExternalId(String userId) {
		return this.getUser(userId).map(CompletableFuture::completedFuture).orElseGet(
				() -> CompletableFuture.failedFuture(OpenemsError.COMMON_AUTHENTICATION_FAILED.exception()));
	}

	@Override
	public Role getUserRole(User user, String edgeId) {
		return EnerosRole.toOpenemsRole(this.getRoles(user.getUserId(), edgeId));
	}

	/** OpenEMS checks the role here before it answers a request itself or passes it on. */
	@Override
	public Role assertRoleIsAtLeast(User user, String edgeId, Role requiredRole, String resource)
			throws OpenemsNamedException {
		try {
			return super.assertRoleIsAtLeast(user, edgeId, requiredRole, resource);
		} catch (OpenemsNamedException e) {
			this.reportRefusal(user, edgeId, resource);
			throw e;
		}
	}

	@Override
	public Role assertRoleIsEqual(User user, String edgeId, Role requiredRole, String resource)
			throws OpenemsNamedException {
		try {
			return super.assertRoleIsEqual(user, edgeId, requiredRole, resource);
		} catch (OpenemsNamedException e) {
			this.reportRefusal(user, edgeId, resource);
			throw e;
		}
	}

	@Override
	public CompletableFuture<List<EdgeMetadata>> getPageDevice(User user, PaginationOptions paginationOptions) {
		final var own = this.edges.values().stream() //
				.filter(edge -> this.getUserRole(user, edge.getId()) != null) //
				.toList();
		// OpenEMS sets the role ADMIN on every entry, so set the real one
		return CompletableFuture.completedFuture(MetadataUtils
				.getPageDevice(user, own, _ -> new JsonObject(), paginationOptions).stream() //
				.flatMap(m -> Optional.ofNullable(this.getUserRole(user, m.id())).map(role -> withRole(m, role)).stream()) //
				.toList());
	}

	@Override
	public CompletableFuture<EdgeMetadata> getEdgeMetadataForUser(User user, String edgeId) {
		final var role = this.getUserRole(user, edgeId);
		final var edge = this.edges.get(edgeId);
		if (role == null || edge == null) {
			this.reportRefusal(user, edgeId, "getEdge");
			// The same answer for both, so that nobody can find out which sites exist
			return CompletableFuture
					.failedFuture(OpenemsError.COMMON_ROLE_UNDEFINED.exception("getEdge", user.getUserId()));
		}
		return CompletableFuture.completedFuture(new EdgeMetadata(edge.getId(), edge.getComment(), edge.getProducttype(),
				edge.getVersion(), role, edge.isOnline(), edge.getLastmessage(), null,
				Optional.ofNullable(edge.getSumState()).orElse(Level.OK), new JsonObject()));
	}

	private static EdgeMetadata withRole(EdgeMetadata m, Role role) {
		return new EdgeMetadata(m.id(), m.comment(), m.producttype(), m.version(), role, m.isOnline(), m.lastmessage(),
				m.firstSetupProtocol(), m.sumState(), m.settings());
	}

	@Override
	public void updateUserLanguage(User user, Language language) {
		this.languages.put(user.getUserId(), language);
	}

	/*
	 * Metadata: requests that EnerOS refuses. Section 8.4 of the Security and
	 * Access Control Plan.
	 */

	private static OpenemsNamedException refused(String reason) {
		return OpenemsError.GENERIC.exception(reason);
	}

	private OpenemsNamedException noSetup(User user, String edgeId, String request) {
		this.reportRefusal(user, edgeId, request);
		return refused("EnerOS gives access to a site only through a role");
	}

	private static OpenemsNamedException inKeycloak() {
		return refused("User accounts are kept in Keycloak");
	}

	@Override
	public Edge addEdgeToUser(User user, String setupPassword) throws OpenemsNamedException {
		throw this.noSetup(user, null, "addEdgeToUser");
	}

	@Override
	public void addEdgeToUser(User user, Edge edge) throws OpenemsNamedException {
		throw this.noSetup(user, edge.getId(), "addEdgeToUser");
	}

	@Override
	public void assertCanSubmitSetupProtocol(User user, JsonObject protocol) throws OpenemsNamedException {
		throw this.noSetup(user, null, "submitSetupProtocol");
	}

	@Override
	public int submitSetupProtocol(User user, JsonObject protocol) throws OpenemsNamedException {
		throw this.noSetup(user, null, "submitSetupProtocol");
	}

	@Override
	public byte[] getSetupProtocol(User user, int setupProtocolId) throws OpenemsNamedException {
		throw this.noSetup(user, null, "getSetupProtocol");
	}

	@Override
	public JsonObject getSetupProtocolData(User user, String edgeId) throws OpenemsNamedException {
		throw this.noSetup(user, edgeId, "getSetupProtocolData");
	}

	@Override
	public SetupProtocolCoreInfo getLatestSetupProtocolCoreInfo(String edgeId) {
		return null;
	}

	@Override
	public List<SetupProtocolCoreInfo> getProtocolsCoreInfo(String edgeId) {
		return List.of();
	}

	@Override
	public void createSerialNumberExtensionProtocol(String edgeId, Map<String, Map<String, String>> serialNumbers,
			List<SetupProtocolItem> items) {
		// EnerOS has no setup protocols
	}

	@Override
	public void registerUser(JsonObject user, String oem) throws OpenemsNamedException {
		throw inKeycloak();
	}

	@Override
	public Map<String, Object> getUserInformation(User user) throws OpenemsNamedException {
		throw inKeycloak();
	}

	@Override
	public void setUserInformation(User user, JsonObject information) throws OpenemsNamedException {
		throw inKeycloak();
	}

	@Override
	public void updateUserSettings(User user, JsonObject settings) throws OpenemsNamedException {
		throw refused("EnerOS does not store UI settings");
	}

	@Override
	public CompletableFuture<Void> updateEdgeSettings(String edgeId, JsonObject settings) {
		// OpenEMS allows this only for its Owner role, but an Operator may not change site settings
		return CompletableFuture.failedFuture(refused("EnerOS does not store UI settings of a site"));
	}

	/*
	 * Metadata: alert settings. EnerOS evaluates alarms in WP-12.
	 */

	@Override
	public UserAlertingSettings getUserAlertingSettings(String edgeId, String userId) {
		return null;
	}

	@Override
	public List<UserAlertingSettings> getUserAlertingSettings(String edgeId) {
		return new java.util.ArrayList<>(); // OpenEMS changes this list
	}

	@Override
	public List<OfflineEdgeAlertingSetting> getEdgeOfflineAlertingSettings(String edgeId) {
		return List.of();
	}

	@Override
	public List<SumStateAlertingSetting> getSumStateAlertingSettings(String edgeId) {
		return List.of();
	}

	@Override
	public void setUserAlertingSettings(User user, String edgeId, List<UserAlertingSettings> settings)
			throws OpenemsException {
		throw new OpenemsException("EnerOS does not offer alert settings yet");
	}

	@Override
	public void logGenericSystemLog(GenericSystemLog systemLog) {
		// Without the values, which can hold a password
		this.log.info("User [{}] on [{}]: {}", systemLog.user().getUserId(), systemLog.edgeId(),
				systemLog.getClass().getSimpleName());
	}
}
