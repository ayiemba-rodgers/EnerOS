package io.eneros.backend.directory;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

import org.osgi.framework.ServiceReference;
import org.osgi.service.component.runtime.ServiceComponentRuntime;
import org.osgi.service.component.runtime.dto.ComponentDescriptionDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Restarts or stops single parts of OpenEMS Backend, outside the thread of the
 * caller.
 */
final class OpenemsParts implements AutoCloseable {

	private static final String UI_CONNECTION = "Ui.Websocket";

	private final Logger log = LoggerFactory.getLogger(OpenemsParts.class);
	private final ExecutorService executor = Executors
			.newThreadPerTaskExecutor(Thread.ofVirtual().name("EnerOS.Directory-", 0).factory());
	/** One change at a time. */
	private final ReentrantLock lock = new ReentrantLock();
	private final ServiceComponentRuntime runtime;

	OpenemsParts(ServiceComponentRuntime runtime) {
		this.runtime = runtime;
	}

	/** Ends all open UI sessions. The UI connects again by itself. */
	void restartUiConnection() {
		this.run("Restart " + UI_CONNECTION, () -> {
			for (var c : this.components(c -> c.name.equals(UI_CONNECTION))) {
				try {
					this.runtime.disableComponent(c).getValue();
				} finally {
					this.runtime.enableComponent(c).getValue();
				}
				this.log.info("Restarted [{}]", UI_CONNECTION);
			}
		});
	}

	/** Stops the component that provides a service, until the next start of Backend. */
	void stopProvider(ServiceReference<?> ref) {
		final var name = String.valueOf(ref.getProperty("component.name"));
		final var bundle = ref.getBundle();
		final var bundleId = bundle == null ? -1 : bundle.getBundleId();
		this.log.error("[{}] also provides users and sites. It could give every user full access. "
				+ "It is stopped. Remove its settings.", name);
		this.run("Stop " + name, () -> {
			for (var c : this.components(c -> c.name.equals(name) && c.bundle.id == bundleId)) {
				this.runtime.disableComponent(c).getValue();
			}
		});
	}

	private List<ComponentDescriptionDTO> components(Predicate<ComponentDescriptionDTO> filter) {
		return this.runtime.getComponentDescriptionDTOs().stream().filter(filter).toList();
	}

	private interface Action {
		void run() throws Exception;
	}

	private void run(String name, Action action) {
		this.executor.execute(() -> {
			this.lock.lock();
			try {
				action.run();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				this.log.error("{} failed: {}", name, e.toString());
			} finally {
				this.lock.unlock();
			}
		});
	}

	@Override
	public void close() {
		// Not shutdownNow: a restart that is cut off would leave the UI connection stopped
		this.executor.shutdown();
	}
}
