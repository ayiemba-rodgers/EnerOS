package io.eneros.backend.permissioncheck;

import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.component.runtime.dto.ComponentDescriptionDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.openems.backend.common.jsonrpc.JsonRpcRequestHandler;

/**
 * Finds each part of Backend that uses the OpenEMS request handler or an OpenEMS
 * login, and is not bound to the EnerOS modules by its settings, and stops it. It looks at the
 * start and after every change, so a setting that is lost later is found too.
 */
final class BindingCheck implements AutoCloseable {

	/** The setting that binds a part to the permission check. */
	static final String TARGET = "(" + PermissionCheck.MARKER + "=true)";
	private static final String LOGIN_TARGET = "(eneros.login=true)";

	/** The services of OpenEMS that must come from an EnerOS module, and the setting for each. */
	private static final Map<String, String> TARGETS = Map.of(//
			JsonRpcRequestHandler.class.getName(), TARGET, //
			"io.openems.backend.authentication.api.AuthUserAuthorizationCodeFlowService", LOGIN_TARGET, //
			"io.openems.backend.authentication.api.AuthUserPasswordAuthenticationService", LOGIN_TARGET);

	/** Any OpenEMS part that starts, and any other change, which is reported after some seconds. */
	private static final String EVENTS = "(|(component.name=*)(service.changecount=*))";

	private final Logger log = LoggerFactory.getLogger(BindingCheck.class);
	private final ExecutorService executor = Executors
			.newSingleThreadExecutor(Thread.ofVirtual().name("EnerOS.BindingCheck-", 0).factory());
	private final AtomicBoolean isWaiting = new AtomicBoolean();
	/** Parts already reported, so that a part that another module starts again is not reported each time. */
	private final Set<String> reported = ConcurrentHashMap.newKeySet();
	private final BundleContext context;
	private final ServiceComponentRuntime runtime;
	private final ServiceListener listener = this::onEvent;

	BindingCheck(BundleContext context, ServiceComponentRuntime runtime) {
		this.context = context;
		this.runtime = runtime;
		try {
			context.addServiceListener(this.listener, EVENTS);
		} catch (InvalidSyntaxException e) {
			throw new IllegalStateException(e);
		}
		this.request();
	}

	private void onEvent(ServiceEvent event) {
		if (event.getType() != ServiceEvent.UNREGISTERING) {
			this.request();
		}
	}

	/** Not in the thread of the event, because OpenEMS is still starting the part. */
	private void request() {
		if (!this.isWaiting.compareAndSet(false, true)) {
			return;
		}
		try {
			this.executor.execute(() -> {
				this.isWaiting.set(false);
				try {
					this.check();
				} catch (RuntimeException e) {
					this.log.error("The binding to the permission check could not be checked: {}", e.toString());
				}
			});
		} catch (RejectedExecutionException e) {
			// This module is stopping
		}
	}

	private void check() {
		for (var part : this.runtime.getComponentDescriptionDTOs()) {
			if (part.name.equals(PermissionCheck.NAME)) {
				continue;
			}
			for (var reference : part.references) {
				final var target = TARGETS.get(reference.interfaceName);
				if (target != null && this.runtime.getComponentConfigurationDTOs(part).stream()
						.anyMatch(c -> !isBound(c.properties, reference.name, target))) {
					this.stop(part, reference.name, target);
				}
			}
		}
	}

	static boolean isBound(Map<String, Object> settings, String reference, String target) {
		return target.equals(settings.get(reference + ".target"));
	}

	private void stop(ComponentDescriptionDTO part, String reference, String target) {
		if (this.reported.add(part.name + " " + reference)) {
			this.log.error("ALARM: [{}] is not bound to the EnerOS modules, so requests or logins could bypass them. "
					+ "It is stopped. Set {}.target={} in its settings and restart Backend.", part.name, reference,
					target);
		}
		try {
			this.runtime.disableComponent(part).getValue();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (InvocationTargetException e) {
			this.log.error("[{}] could not be stopped: {}", part.name, String.valueOf(e.getCause()));
		}
	}

	@Override
	public void close() {
		this.context.removeServiceListener(this.listener);
		// Not shutdownNow: a stop that has started is finished
		this.executor.shutdown();
	}
}
