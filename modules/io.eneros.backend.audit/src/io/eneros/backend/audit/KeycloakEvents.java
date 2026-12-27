package io.eneros.backend.audit;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditEvent.Result;
import io.eneros.backend.audit.api.AuditEvent.Type;

/**
 * Reads the login and account events of Keycloak. A failed login never reaches
 * Backend, so only Keycloak knows about it.
 */
final class KeycloakEvents implements AutoCloseable {

	private static final Duration TIMEOUT = Duration.ofSeconds(10);
	private static final int PAGE = 500;
	/** Keycloak can store an event a moment after a newer one, so the last minute is read again. */
	private static final long OVERLAP = 60_000;
	private static final List<String> TYPES = List.of("LOGIN", "LOGIN_ERROR", "LOGOUT", "LOGOUT_ERROR",
			"CODE_TO_TOKEN_ERROR", "CLIENT_LOGIN_ERROR", "UPDATE_CREDENTIAL", "UPDATE_CREDENTIAL_ERROR",
			"REMOVE_CREDENTIAL", "REMOVE_CREDENTIAL_ERROR", "USER_DISABLED_BY_TEMPORARY_LOCKOUT",
			"USER_DISABLED_BY_TEMPORARY_LOCKOUT_ERROR", "USER_DISABLED_BY_PERMANENT_LOCKOUT",
			"USER_DISABLED_BY_PERMANENT_LOCKOUT_ERROR");

	/** An event, how often it happened, when, and its ID in Keycloak. */
	record Found(AuditEvent event, int count, Instant time, String ref) {
	}

	/** How far one kind of event was read: the ID and time of the events in the last minute. */
	static final class Position {
		private final TreeMap<String, Long> recent = new TreeMap<>();
		private long time;

		static Position from(JsonElement json) {
			final var result = new Position();
			if (json != null) {
				final var o = json.getAsJsonObject();
				result.time = o.get("time").getAsLong();
				o.getAsJsonObject("recent").entrySet()
						.forEach(e -> result.recent.put(e.getKey(), e.getValue().getAsLong()));
			}
			return result;
		}

		JsonObject toJson() {
			final var o = new JsonObject();
			o.addProperty("time", this.time);
			final var r = new JsonObject();
			this.recent.forEach(r::addProperty);
			o.add("recent", r);
			return o;
		}

		private long from() {
			return Math.max(0, this.time - OVERLAP);
		}

		/** Returns true if the event was not read before. */
		private boolean add(String id, long time) {
			this.time = Math.max(this.time, time);
			return this.recent.putIfAbsent(id, time) == null;
		}

		private void forgetOld() {
			this.recent.values().removeIf(t -> t < this.from());
		}
	}

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
	private final URI tokenUri;
	private final String adminUrl;
	private final String credentials;
	private String token;
	private Instant tokenEnd = Instant.EPOCH;

	KeycloakEvents(String url, String realm, String clientId, String clientSecret) {
		final var base = url.replaceAll("/+$", "");
		this.tokenUri = URI.create(base + "/realms/" + realm + "/protocol/openid-connect/token");
		this.adminUrl = base + "/admin/realms/" + realm;
		this.credentials = "grant_type=client_credentials&client_id=" + URLEncoder.encode(clientId, UTF_8)
				+ "&client_secret=" + URLEncoder.encode(clientSecret, UTF_8);
	}

	/** Reads the next login and account events of users. */
	List<Found> readUserEvents(Position position) throws IOException, InterruptedException {
		return convertUserEvents(this.read("/events?" //
				+ TYPES.stream().map(t -> "type=" + t).collect(Collectors.joining("&")) + "&", position));
	}

	/** Reads the next changes that an administrator made in Keycloak. */
	List<Found> readAdminEvents(Position position) throws IOException, InterruptedException {
		return convertAdminEvents(this.read("/admin-events?", position));
	}

	private List<JsonObject> read(String path, Position position) throws IOException, InterruptedException {
		final var result = new ArrayList<JsonObject>();
		// Fixed for the whole loop, because the position moves with each event
		final var from = position.from();
		for (var first = 0;; first += PAGE) {
			final var page = this.get(path + "dateFrom=" + from + "&direction=asc&first=" + first + "&max=" + PAGE);
			for (var element : page) {
				final var event = element.getAsJsonObject();
				if (position.add(event.get("id").getAsString(), event.get("time").getAsLong())) {
					result.add(event);
				}
			}
			if (page.size() < PAGE || result.size() >= 10 * PAGE) {
				position.forgetOld();
				return result;
			}
		}
	}

	private JsonArray get(String path) throws IOException, InterruptedException {
		if (Instant.now().isAfter(this.tokenEnd)) {
			final var answer = this.send(HttpRequest.newBuilder(this.tokenUri)
					.header("Content-Type", "application/x-www-form-urlencoded")
					.POST(BodyPublishers.ofString(this.credentials))).getAsJsonObject();
			this.token = answer.get("access_token").getAsString();
			this.tokenEnd = Instant.now().plusSeconds(answer.get("expires_in").getAsLong() / 2);
		}
		return this.send(HttpRequest.newBuilder(URI.create(this.adminUrl + path)) //
				.header("Authorization", "Bearer " + this.token)).getAsJsonArray();
	}

	private JsonElement send(HttpRequest.Builder request) throws IOException, InterruptedException {
		final var response = this.http.send(request.timeout(TIMEOUT).build(), BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			this.tokenEnd = Instant.EPOCH;
			// Without the body, which could hold a secret
			throw new IOException("Keycloak answers with status " + response.statusCode());
		}
		try {
			return JsonParser.parseString(response.body());
		} catch (RuntimeException e) {
			throw new IOException("Keycloak gives an answer that cannot be read");
		}
	}

	/** Equal errors are counted together, because anybody can cause them. */
	static List<Found> convertUserEvents(List<JsonObject> events) {
		final var result = new ArrayList<Found>();
		final var errors = new LinkedHashMap<AuditEvent, Found>();
		for (var e : events) {
			final var type = text(e, "type");
			final var error = text(e, "error");
			// Never the name that was typed in: people type their password there by mistake
			final var user = text(e, "userId");
			final var event = new AuditEvent(type.startsWith("LOG") ? Type.LOGIN : Type.ACCOUNT,
					user == null ? "unknown user" : user, null, null, type.replace("_ERROR", ""), null,
					error == null ? Result.SUCCEEDED : Result.REFUSED, error);
			final var time = Instant.ofEpochMilli(e.get("time").getAsLong());
			if (error == null) {
				result.add(new Found(event, 1, time, text(e, "id")));
			} else {
				errors.merge(event, new Found(event, 1, time, text(e, "id")),
						(a, b) -> new Found(event, a.count + 1, a.time, a.ref));
			}
		}
		result.addAll(errors.values());
		result.sort(java.util.Comparator.comparing(Found::time));
		return result;
	}

	static List<Found> convertAdminEvents(List<JsonObject> events) {
		return events.stream().map(e -> {
			final var by = e.has("authDetails") ? e.getAsJsonObject("authDetails") : new JsonObject();
			final var error = text(e, "error");
			return new Found(
					new AuditEvent(Type.ACCOUNT, text(by, "userId"), null, null,
							text(e, "operationType") + "_" + text(e, "resourceType"), text(e, "resourcePath"),
							error == null ? Result.SUCCEEDED : Result.FAILED, error),
					1, Instant.ofEpochMilli(e.get("time").getAsLong()), text(e, "id"));
		}).toList();
	}

	private static String text(JsonObject o, String name) {
		return o.has(name) && o.get(name).isJsonPrimitive() ? o.get(name).getAsString() : null;
	}


	@Override
	public void close() {
		this.http.shutdownNow();
	}
}
