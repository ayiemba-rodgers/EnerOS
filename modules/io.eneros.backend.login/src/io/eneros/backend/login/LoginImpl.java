package io.eneros.backend.login;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.Designate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.eneros.backend.login.Keycloak.Tokens;
import io.openems.backend.authentication.api.AuthUserAuthorizationCodeFlowService;
import io.openems.backend.authentication.api.AuthUserPasswordAuthenticationService;
import io.openems.backend.authentication.api.model.OAuthToken;
import io.openems.backend.authentication.api.model.PasswordAuthenticationResult;
import io.openems.backend.authentication.api.model.response.InitiateConnectResponse;
import io.openems.backend.common.uiwebsocket.UiWebsocket;
import io.openems.common.exceptions.OpenemsError;

/**
 * Logs users in on Keycloak's own page, refuses passwords, and ends each session
 * at the logout or when Keycloak ends it. Replaces {@code Authentication.OAuth}
 * of OpenEMS, which writes login codes and tokens to the log. See the Security
 * and Access Control Plan, section 7.1.
 */
@Designate(ocd = Config.class, factory = false)
@Component(//
		name = "EnerOS.Login", //
		configurationPolicy = ConfigurationPolicy.REQUIRE, //
		immediate = true, //
		property = { //
				LoginImpl.MARKER + "=true", //
				"service.ranking:Integer=1000" //
		})
public final class LoginImpl implements AuthUserAuthorizationCodeFlowService, AuthUserPasswordAuthenticationService {

	/** The UI connection is bound to this module with the target {@code (eneros.login=true)}. */
	static final String MARKER = "eneros.login";

	private interface Action<T> {
		T run() throws IOException, InterruptedException;
	}

	private final Logger log = LoggerFactory.getLogger(LoginImpl.class);
	private final LoginIds ids = new LoginIds();
	private final ExecutorService executor = Executors
			.newThreadPerTaskExecutor(Thread.ofVirtual().name("EnerOS.Login-", 0).factory());
	private final ScheduledExecutorService timer = Executors
			.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("EnerOS.Login").factory());
	private final Keycloak keycloak;
	private final Sessions sessions;
	private volatile UiConnections connections;

	@Activate
	public LoginImpl(Config config) {
		for (var url : List.of(config.keycloakUrl(), config.uiUrl())) {
			if (!url.startsWith("https://")) {
				this.log.error("EnerOS Login cannot start. No user can log in: [{}] must start with https://", url);
				throw new IllegalArgumentException("The addresses must start with https://");
			}
		}
		this.keycloak = new Keycloak(config.keycloakUrl(), config.realm(), config.uiUrl(), config.clientId(),
				config.clientSecret());
		this.sessions = new Sessions(this.keycloak::refresh, this.executor);
		this.timer.scheduleWithFixedDelay(this::check, 1, 1, TimeUnit.SECONDS);
		this.log.info("The login is ready");
	}

	@Deactivate
	void deactivate() {
		this.timer.shutdownNow();
		this.executor.shutdownNow();
		this.keycloak.close();
		final var c = this.connections;
		if (c != null) {
			// Nobody could end these sessions later
			c.get().stream().filter(s -> s.token() != null).forEach(Sessions.Connection::close);
		}
	}

	@Reference(//
			cardinality = ReferenceCardinality.OPTIONAL, //
			policy = ReferencePolicy.DYNAMIC, //
			policyOption = ReferencePolicyOption.GREEDY)
	synchronized void bindUi(UiWebsocket ui) {
		try {
			this.connections = new UiConnections(ui);
		} catch (ReflectiveOperationException e) {
			this.connections = null;
			this.log.error("ALARM: The UI connections cannot be watched with this OpenEMS version. "
					+ "No user can log in: {}", e.toString());
		}
	}

	synchronized void unbindUi(UiWebsocket ui) {
		// The new UI connection can be bound before the old one is unbound
		if (this.connections != null && this.connections.ui == ui) {
			this.connections = null;
		}
	}

	private void check() {
		final var c = this.connections;
		try {
			this.sessions.check(c == null ? List.of() : c.get(), Instant.now());
		} catch (RuntimeException e) {
			this.log.error("The sessions cannot be checked: {}", e.toString());
		}
	}

	/*
	 * Login
	 */

	@Override
	public CompletableFuture<InitiateConnectResponse> initiateConnect(String oem, String redirectUri) {
		// The return address is the one in the settings, not the one in the request
		final var now = Instant.now();
		final var id = this.ids.create(now);
		return CompletableFuture.completedFuture(new InitiateConnectResponse(id, id,
				this.keycloak.loginUrl(id, LoginIds.challenge(this.ids.codeVerifier(id, now)))));
	}

	@Override
	public CompletableFuture<OAuthToken> tokenByCode(String oem, String identifier, String code) {
		return this.login(() -> {
			final var codeVerifier = this.ids.codeVerifier(identifier, Instant.now());
			if (codeVerifier == null) {
				throw new IOException("The login was not started here, or it took too long");
			}
			return this.keycloak.login(code, codeVerifier);
		});
	}

	@Override
	public CompletableFuture<OAuthToken> tokenByRefreshToken(String oem, String refreshToken) {
		return this.login(() -> this.keycloak.refresh(refreshToken));
	}

	private CompletableFuture<OAuthToken> login(Action<Tokens> action) {
		final var result = new CompletableFuture<OAuthToken>();
		this.run(() -> {
			if (this.connections == null) {
				throw new IOException("The UI connections cannot be watched");
			}
			final var t = action.run();
			this.sessions.add(t, Instant.now());
			return new OAuthToken(t.userId(), t.name(), t.accessToken(), t.refreshToken());
		}).whenComplete((token, e) -> {
			if (e != null) {
				result.completeExceptionally(e);
				return;
			}
			// OpenEMS stores the token in the connection during this call
			result.complete(token);
			// Look at the connection now, so that a quick logout is noticed too
			this.check();
		});
		return result;
	}

	@Override
	public CompletableFuture<Void> validate(String accessToken) {
		return this.sessions.isValid(accessToken, Instant.now()) ? CompletableFuture.completedFuture(null) : refused();
	}

	@Override
	public CompletableFuture<Void> logout(String token) {
		final var refreshToken = this.sessions.remove(token);
		if (refreshToken == null) {
			return CompletableFuture.completedFuture(null);
		}
		return this.<Void>run(() -> {
			this.keycloak.logout(refreshToken);
			return null;
		}).exceptionally(_ -> null); // logged; the session has ended here in any case
	}

	private <T> CompletableFuture<T> run(Action<T> action) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return action.run();
			} catch (IOException e) {
				this.log.warn("A login or logout has failed: {}", e.getMessage());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			throw new CompletionException(OpenemsError.COMMON_AUTHENTICATION_FAILED.exception());
		}, this.executor);
	}

	/*
	 * Passwords belong on Keycloak's page only
	 */

	private static <T> CompletableFuture<T> refused() {
		return CompletableFuture.failedFuture(OpenemsError.COMMON_AUTHENTICATION_FAILED.exception());
	}

	@Override
	public CompletableFuture<PasswordAuthenticationResult> authenticateWithPassword(String username, String password) {
		return refused();
	}

	@Override
	public CompletableFuture<PasswordAuthenticationResult> authenticateWithToken(String token) {
		return refused();
	}
}
