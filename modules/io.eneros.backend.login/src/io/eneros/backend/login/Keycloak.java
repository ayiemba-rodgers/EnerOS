package io.eneros.backend.login;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** The requests to Keycloak. No message holds a code, token, or secret. */
final class Keycloak implements AutoCloseable {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);

	/** Keycloak has answered, and does not accept the login any more. */
	static final class RefusedException extends IOException {
		private static final long serialVersionUID = 1L;

		RefusedException(String message) {
			super(message);
		}
	}

	/**
	 * The answer to a login.
	 *
	 * @param userId       the ID of the user ("sub")
	 * @param name         the user name
	 * @param accessToken  the access token
	 * @param refreshToken the refresh token
	 * @param checkAfter   how long the access token is valid
	 * @param validFor     how long the refresh token is valid
	 */
	record Tokens(String userId, String name, String accessToken, String refreshToken, Duration checkAfter,
			Duration validFor) {

		@Override
		public String toString() {
			return "Tokens[" + this.userId + "]";
		}
	}

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
	private final String issuer;
	private final String endpoints;
	private final String clientId;
	private final String clientSecret;
	private final String redirectUri;

	Keycloak(String url, String realm, String uiUrl, String clientId, String clientSecret) {
		this.issuer = withoutSlash(url) + "/realms/" + realm;
		this.endpoints = this.issuer + "/protocol/openid-connect/";
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.redirectUri = withoutSlash(uiUrl) + "/oauthcallback";
	}

	private static String withoutSlash(String url) {
		return url.replaceAll("/+$", "");
	}

	/** Gets the address of the login page. Only the address of the UI is allowed as the return address. */
	String loginUrl(String state, String codeChallenge) {
		final var p = new LinkedHashMap<String, String>();
		p.put("client_id", this.clientId);
		p.put("response_type", "code");
		p.put("scope", "openid");
		p.put("redirect_uri", this.redirectUri);
		p.put("state", state);
		p.put("code_challenge", codeChallenge);
		p.put("code_challenge_method", "S256");
		return this.endpoints + "auth?" + encode(p);
	}

	Tokens login(String code, String codeVerifier) throws IOException, InterruptedException {
		return this.tokens(Map.of("grant_type", "authorization_code", "code", code, "code_verifier", codeVerifier,
				"redirect_uri", this.redirectUri));
	}

	Tokens refresh(String refreshToken) throws IOException, InterruptedException {
		return this.tokens(Map.of("grant_type", "refresh_token", "refresh_token", refreshToken));
	}

	void logout(String refreshToken) throws IOException, InterruptedException {
		this.post("logout", Map.of("refresh_token", refreshToken));
	}

	/** The answer comes from Keycloak itself over TLS, so its signature needs no further check. */
	private Tokens tokens(Map<String, String> parameters) throws IOException, InterruptedException {
		final var body = this.post("token", parameters).body();
		try {
			final var o = JsonParser.parseString(body).getAsJsonObject();
			final var accessToken = o.get("access_token").getAsString();
			final var claims = claims(accessToken);
			if (!this.issuer.equals(claims.get("iss").getAsString())
					|| !this.clientId.equals(claims.get("azp").getAsString())) {
				throw new IOException("Keycloak gives a token for another realm or client");
			}
			final var userId = claims.get("sub").getAsString();
			final var name = claims.has("preferred_username") ? claims.get("preferred_username").getAsString() : userId;
			return new Tokens(userId, name, accessToken, o.get("refresh_token").getAsString(),
					Duration.ofSeconds(o.get("expires_in").getAsLong()),
					Duration.ofSeconds(o.get("refresh_expires_in").getAsLong()));
		} catch (RuntimeException e) {
			throw new IOException("Keycloak gives an answer that cannot be read");
		}
	}

	private static JsonObject claims(String token) {
		return JsonParser.parseString(new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), UTF_8))
				.getAsJsonObject();
	}

	private HttpResponse<String> post(String endpoint, Map<String, String> parameters)
			throws IOException, InterruptedException {
		final var all = new LinkedHashMap<>(parameters);
		all.put("client_id", this.clientId);
		all.put("client_secret", this.clientSecret);
		final var response = this.http.send(HttpRequest.newBuilder(URI.create(this.endpoints + endpoint)) //
				.timeout(TIMEOUT) //
				.header("Content-Type", "application/x-www-form-urlencoded") //
				.POST(BodyPublishers.ofString(encode(all))).build(), BodyHandlers.ofString());
		final var status = response.statusCode();
		if (status == 400 && error(response.body()).equals("invalid_grant")) {
			throw new RefusedException("Keycloak does not accept the login (any more)");
		}
		if (status / 100 != 2) {
			// For example, a wrong client secret, or Keycloak is starting
			throw new IOException("Keycloak answers with status " + status);
		}
		return response;
	}

	private static String error(String body) {
		try {
			return JsonParser.parseString(body).getAsJsonObject().get("error").getAsString();
		} catch (RuntimeException e) {
			return "";
		}
	}

	private static String encode(Map<String, String> parameters) {
		return parameters.entrySet().stream()
				.map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), UTF_8)) //
				.collect(Collectors.joining("&"));
	}

	@Override
	public void close() {
		this.http.shutdownNow();
	}
}
