package io.eneros.edge.access;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.hooks.service.EventListenerHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.framework.hooks.service.ListenerHook.ListenerInfo;

/** Hides the original services from every module except this one. */
final class HideOriginals implements FindHook, EventListenerHook {

	private static final String META_TYPE = "org.osgi.service.metatype.MetaTypeService";
	private static final String USERS = "io.openems.edge.common.user.UserService";
	private static final String REQUESTS = "io.openems.edge.common.jsonapi.JsonApi";
	/** The first handlers that a request of the local UI reaches. */
	private static final String ENTRY = "edge.websocket.root";

	static final String FILTER = "(|(objectClass=" + META_TYPE + ")(objectClass=" + USERS + ")(&(objectClass="
			+ REQUESTS + ")(entry=" + ENTRY + ")))";

	private final Bundle own;

	HideOriginals(Bundle own) {
		this.own = own;
	}

	private boolean isHidden(ServiceReference<?> reference) {
		if (reference.getBundle() == this.own) {
			return false;
		}
		final var types = Arrays.asList((String[]) reference.getProperty(Constants.OBJECTCLASS));
		return types.contains(META_TYPE) || types.contains(USERS)
				|| types.contains(REQUESTS) && ENTRY.equals(reference.getProperty("entry"));
	}

	private boolean maySee(BundleContext context) {
		final var bundle = context.getBundle();
		return bundle == this.own || bundle.getBundleId() == Constants.SYSTEM_BUNDLE_ID;
	}

	@Override
	public void find(BundleContext context, String name, String filter, boolean allServices,
			Collection<ServiceReference<?>> references) {
		if (!this.maySee(context)) {
			references.removeIf(this::isHidden);
		}
	}

	@Override
	public void event(ServiceEvent event, Map<BundleContext, Collection<ListenerInfo>> listeners) {
		if (event.getType() != ServiceEvent.UNREGISTERING && this.isHidden(event.getServiceReference())) {
			listeners.keySet().removeIf(c -> !this.maySee(c));
		}
	}
}
