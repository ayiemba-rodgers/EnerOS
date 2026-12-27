package io.eneros.edge.access;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.EventListenerHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.service.metatype.MetaTypeService;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.openems.edge.common.jsonapi.JsonApi;
import io.openems.edge.common.user.UserService;

/**
 * Puts EnerOS checks in front of three OpenEMS services on Edge: the description
 * of the settings, the local users, and the requests of the local UI. See the
 * Security and Access Control Plan, section 7.5.
 *
 * <p>
 * The other modules see only the replacement, never the original. If a
 * replacement cannot be made, the original stays hidden. This module must start
 * before all OpenEMS modules (start level 16).
 */
public final class Activator implements BundleActivator, ServiceTrackerCustomizer<Object, ServiceRegistration<?>> {

	private final Logger log = LoggerFactory.getLogger(Activator.class);
	private final List<ServiceRegistration<?>> hooks = new ArrayList<>();
	private final PasswordLimit passwordLimit = new PasswordLimit(System::nanoTime);
	private final Sessions sessions = new Sessions(System::nanoTime);
	private BundleContext context;
	private ServiceTracker<Object, ServiceRegistration<?>> originals;
	private ScheduledExecutorService timer;

	@Override
	public void start(BundleContext context) throws Exception {
		this.context = context;
		final var hiding = new HideOriginals(context.getBundle());
		this.hooks.add(context.registerService(FindHook.class, hiding, null));
		this.hooks.add(context.registerService(EventListenerHook.class, hiding, null));
		this.originals = new ServiceTracker<>(context, context.createFilter(HideOriginals.FILTER), this);
		this.originals.open();
		this.timer = Executors
				.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("EnerOS.EdgeAccess").factory());
		this.timer.scheduleWithFixedDelay(this::checkSessions, 1, 1, TimeUnit.SECONDS);
		this.log.info("The local login and the secrets of the configuration are protected");
	}

	@Override
	public void stop(BundleContext context) {
		this.timer.shutdownNow();
		this.sessions.endAll();
		this.originals.close();
		this.hooks.forEach(ServiceRegistration::unregister);
		this.hooks.clear();
	}

	private void checkSessions() {
		try {
			this.sessions.check();
		} catch (RuntimeException e) {
			this.log.error("The local sessions cannot be checked: {}", e.toString());
		}
	}

	@Override
	public ServiceRegistration<?> addingService(ServiceReference<Object> reference) {
		if (reference.getBundle() == this.context.getBundle()) {
			return null; // a replacement
		}
		final var properties = new Hashtable<String, Object>();
		for (var key : reference.getPropertyKeys()) {
			if (!key.equals(Constants.OBJECTCLASS) && !key.startsWith("service.")) {
				properties.put(key, reference.getProperty(key));
			}
		}
		return switch (this.context.getService(reference)) {
		case MetaTypeService s -> this.context.registerService(MetaTypeService.class,
				new SecretSettings(s, new ConfiguredValues(this.context)), properties);
		case UserService s ->
			this.context.registerService(UserService.class, new LimitedUserService(s, this.passwordLimit), properties);
		case JsonApi s -> this.context.registerService(JsonApi.class,
				new LoginGate(s, this.sessions, () -> this.service(UserService.class)), properties);
		case null, default -> null;
		};
	}

	@Override
	public void modifiedService(ServiceReference<Object> reference, ServiceRegistration<?> replacement) {
		// The properties that are used here do not change
	}

	@Override
	public void removedService(ServiceReference<Object> reference, ServiceRegistration<?> replacement) {
		replacement.unregister();
		this.context.ungetService(reference);
	}

	/** Returns the replacement of a service, or null if there is none now. */
	private <T> T service(Class<T> type) {
		try {
			return this.context.getServiceReferences(type, null).stream()
					.filter(r -> r.getBundle() == this.context.getBundle()).findFirst().map(this.context::getService)
					.orElse(null);
		} catch (InvalidSyntaxException e) {
			throw new IllegalStateException(e);
		}
	}
}
