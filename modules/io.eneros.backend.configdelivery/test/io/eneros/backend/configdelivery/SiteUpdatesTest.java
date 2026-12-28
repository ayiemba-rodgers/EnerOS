package io.eneros.backend.configdelivery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.eneros.backend.audit.api.AuditEvent;
import io.eneros.backend.audit.api.AuditLog;
import io.eneros.backend.configdelivery.api.ConfigUpdates.Action;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.exceptions.OpenemsException;
import io.openems.common.session.Role;
import io.openems.common.types.EdgeConfig;

class SiteUpdatesTest {

	private static final String SNAPSHOT = """
			{"format":1,"edgeId":"edge0","version":"1-abc","components":[{"id":"meter0","settings":{"port":502},"secrets":["Code"]}]}""";

	private static final String TEMPLATE = """
			{"kind":"template","format":1,"version":"7-xyz","components":[{"id":"meter0","settings":{"port":502},"secrets":["Code"],"siteValues":["ip"]}]}""";

	/** Follows the rules of the Edge configuration store. */
	private static final class FakeEdge implements EdgeLink {
		private final List<JsonObject> versions = new ArrayList<>();
		private final Map<String, JsonObject> results = new LinkedHashMap<>();
		private final List<String> asked = new ArrayList<>();
		private Object connection;
		private String snapshot = "{\"snapshot\":" + SNAPSHOT.replace("\"edgeId\":\"edge0\",", "") + "}";
		private String template = TEMPLATE;
		private String lastMethod;
		private String fault;
		private boolean isStarting;
		private boolean loseUpdate;
		private boolean loseAnswer;
		private boolean refuse;
		private boolean leaveOut;
		private Runnable onStatus = () -> {
		};

		private FakeEdge() {
			this.change(null);
		}

		private String active() {
			return this.versions.getLast().get("id").getAsString();
		}

		private String change(String updateId) {
			final var version = new JsonObject();
			version.addProperty("id", this.versions.size() + 1 + "-abc");
			if (updateId != null) {
				version.addProperty("updateId", updateId);
			}
			this.versions.add(version);
			return this.active();
		}

		@Override
		public Object connection() {
			return this.connection;
		}

		private void addVersions(JsonObject result, String since) {
			final var list = new JsonArray();
			var known = since == null;
			for (var version : this.versions) {
				if (known) {
					list.add(version);
				}
				known |= version.get("id").getAsString().equals(since);
			}
			result.addProperty("activeVersion", this.active());
			result.addProperty("versionKnown", known);
			result.add("versions", list);
		}

		@Override
		public JsonObject ask(String userId, String userName, Role role, String method, JsonObject params)
				throws Exception {
			if (this.connection == null) {
				throw new OpenemsException("not connected");
			}
			if (method.equals(SiteUpdates.STATUS)) {
				this.asked.add("status");
				this.onStatus.run();
				final var result = new JsonObject();
				this.addVersions(result, params.has("since") ? params.get("since").getAsString() : null);
				result.add("components", JsonParser.parseString(this.leaveOut ? "{\"ess0\":{}}" : """
						{"meter0":{"factoryId":"Meter","properties":{"apiKey":"LEAKED"}}}"""));
				if (this.fault != null) {
					result.add("faults", JsonParser.parseString(this.fault));
				}
				result.addProperty("faultsKnown", this.fault != null || !this.isStarting);
				return result;
			}
			if (method.equals("enerosExportSnapshot")) {
				this.asked.add(userId + " export");
				return JsonParser.parseString(this.snapshot).getAsJsonObject();
			}
			if (method.equals("enerosMakeTemplate")) {
				this.asked.add(userId + " " + params);
				return JsonParser.parseString("{\"template\":" + this.template + "}").getAsJsonObject();
			}
			assertEquals(Role.ADMIN, role);
			this.lastMethod = method;
			final var id = params.get("updateId").getAsString();
			this.asked.add(userId + " " + params.get(params.has("operations") ? "operations"
					: params.has("secrets") ? "secrets" : params.has("values") ? "values" : "snapshot"));
			if (this.loseUpdate) {
				throw new OpenemsException("Websocket connection closed");
			}
			final var result = this.results.computeIfAbsent(id, _ -> {
				final var r = new JsonObject();
				r.addProperty("updateId", id);
				if (this.refuse) {
					r.addProperty("state", "REJECTED");
					r.addProperty("reason", "bad value " + params.get("operations"));
				} else if (params.get("basedOn").getAsString().equals(this.active())) {
					r.addProperty("state", "ACTIVE");
					r.addProperty("version", this.change(id));
				} else {
					r.addProperty("state", "SUPERSEDED");
				}
				return r;
			}).deepCopy();
			this.addVersions(result, params.get("basedOn").getAsString());
			if (this.loseAnswer) {
				throw new OpenemsException("Websocket connection closed");
			}
			return result;
		}

		private long sent() {
			return this.asked.stream().filter(a -> !a.equals("status")).count();
		}
	}

	private static final class FakeClock extends Clock {
		private Instant now = Instant.parse("2026-12-28T00:00:00Z");

		@Override
		public Instant instant() {
			return this.now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}

	@TempDir
	private Path folder;

	private final FakeEdge edge = new FakeEdge();
	private final FakeClock clock = new FakeClock();
	private final Set<String> engineers = new HashSet<>(Set.of("eng1", "eng2"));
	private final List<String> audit = new ArrayList<>();
	private boolean auditFails;
	private SiteUpdates sut;

	@BeforeEach
	void start() throws IOException {
		this.sut = new SiteUpdates("edge0", this.folder, this.edge, this.engineers::contains, new AuditLog() {
			@Override
			public void record(AuditEvent event) throws OpenemsException {
				if (SiteUpdatesTest.this.auditFails) {
					throw new OpenemsException("no disk");
				}
				this.recordRepeated(event);
			}

			@Override
			public void recordRepeated(AuditEvent e) {
				SiteUpdatesTest.this.audit.add(e.actor() + " " + e.operation() + " " + e.result() + " " + e.detail());
			}
		}, this.clock, Duration.ofDays(7));
	}

	/** Lets Edge report once, so that Backend knows its component types. */
	private void meetEdge() throws Exception {
		this.edge.connection = new Object();
		this.sut.setTypes(EdgeConfig.fromJson(JsonParser.parseString("""
				{"components":{},"factories":{"Meter":{"name":"","description":"","natureIds":[],"properties":[
				{"id":"Code","name":"","description":"","isRequired":false,"isPassword":true,"schema":{}},
				{"id":"port","name":"","description":"","isRequired":false,"isPassword":false,"schema":{}}]}}}""")
				.getAsJsonObject()));
		this.sut.work();
	}

	private static JsonObject params(String basedOn, String setting, String value) {
		return JsonParser.parseString("""
				{"basedOn":"%s","operations":[{"method":"updateComponentConfig","junk":1,"params":{"componentId":"meter0",
				"properties":[{"name":"%s","value":"%s"}]}}]}""".formatted(basedOn, setting, value)).getAsJsonObject();
	}

	private JsonObject submit(String user, String basedOn, String setting, String value) throws OpenemsNamedException {
		return this.sut.submit(user, "Name", params(basedOn, setting, value));
	}

	private String submit(String basedOn) throws OpenemsNamedException {
		return this.submit("eng1", basedOn, "port", "502").get("updateId").getAsString();
	}

	private JsonObject get(String id) {
		return this.sut.getUpdates(1000).getAsJsonArray("updates").asList().stream().map(u -> u.getAsJsonObject())
				.filter(u -> u.get("updateId").getAsString().equals(id)).findFirst().orElseThrow();
	}

	private String state(String id) {
		return this.get(id).get("state").getAsString();
	}

	private String allFiles() throws IOException {
		final var result = new StringBuilder();
		try (var files = java.nio.file.Files.walk(this.folder)) {
			for (var file : files.filter(java.nio.file.Files::isRegularFile).toList()) {
				result.append(java.nio.file.Files.readString(file));
			}
		}
		return result.toString();
	}

	private static JsonObject id(String id) {
		final var result = new JsonObject();
		result.addProperty("updateId", id);
		return result;
	}

	@Test
	void sendsAnUpdateAndRecordsIt() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		assertEquals("VALID", this.state(id));
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertEquals("2-abc", this.get(id).get("version").getAsString());
		assertEquals(List.of("eng1 enerosSubmitConfigUpdate STARTED null", "eng1 enerosSubmitConfigUpdate SUCCEEDED ACTIVE"),
				this.audit);
		final var config = this.sut.getConfiguration("1-abc");
		assertEquals("2-abc", config.get("activeVersion").getAsString());
		assertTrue(config.get("isCurrent").getAsBoolean());
		assertEquals(1, config.getAsJsonArray("versions").size());
		assertFalse(this.sut.hasWork());
		assertFalse(this.edge.asked.toString().contains("junk"));
	}

	@Test
	void doesNotShowAnOldVersionAsTheCurrentOne() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		final var seen = new ArrayList<String>();
		this.edge.onStatus = () -> { // the update has ended, and its report is not there yet
			try {
				seen.add(this.state(id) + " " + this.sut.getConfiguration(null).get("activeVersion").getAsString() + " "
						+ this.sut.getConfiguration(null).get("isCurrent").getAsBoolean());
			} catch (OpenemsNamedException e) {
				throw new IllegalStateException(e);
			}
		};
		this.sut.work();
		assertEquals(List.of("ACTIVE 1-abc false"), seen);
	}

	@Test
	void holdsUpdatesForAnOfflineSiteAndKeepsTheirOrder() throws Exception {
		this.meetEdge();
		this.edge.connection = null;
		this.sut.work();
		final var first = this.submit("1-abc");
		final var second = this.submit("1-abc");
		this.sut.work();
		assertEquals(0, this.edge.sent());
		this.start(); // Backend restarts
		this.edge.connection = new Object();
		this.edge.asked.clear();
		this.sut.work();
		assertEquals("status", this.edge.asked.getFirst()); // the report comes before any update
		assertEquals("ACTIVE", this.state(first));
		assertEquals("SUPERSEDED", this.state(second));
		assertEquals(2, this.edge.sent());
		assertEquals(1, this.get(second).getAsJsonArray("versions").size());
		this.sut.work();
		assertEquals(2, this.edge.sent()); // never sent again
	}

	@Test
	void showsWhatChangedOnSite() throws Exception {
		this.meetEdge();
		this.edge.connection = null;
		final var id = this.submit("1-abc");
		this.edge.change(null);
		this.edge.connection = new Object();
		this.sut.work();
		assertEquals("SUPERSEDED", this.state(id));
		assertEquals("2-abc", this.get(id).get("activeVersion").getAsString());
		assertEquals("2-abc",
				this.get(id).getAsJsonArray("versions").get(0).getAsJsonObject().get("id").getAsString());
	}

	@Test
	void findsTheResultWhenTheAnswerIsLost() throws Exception {
		this.meetEdge();
		final var applied = this.submit("1-abc");
		this.edge.loseAnswer = true;
		this.sut.work();
		assertEquals("DELIVERED", this.state(applied));
		assertThrows(OpenemsNamedException.class, () -> this.sut.withdraw("eng1", id(applied)));
		this.edge.loseAnswer = false;
		this.start();
		this.sut.work();
		assertEquals("ACTIVE", this.state(applied));
		assertEquals(1, this.edge.sent()); // the report was enough
		assertEquals(2, this.edge.versions.size());

		// Edge never got this one, so it is sent again
		final var lost = this.submit("2-abc");
		this.edge.loseUpdate = true;
		this.sut.work();
		assertEquals("DELIVERED", this.state(lost));
		this.edge.loseUpdate = false;
		this.sut.work();
		assertEquals("ACTIVE", this.state(lost));
		assertEquals(3, this.edge.versions.size());
	}

	@Test
	void doesNotBlockTheOthersWhenEdgeNeverConfirms() throws Exception {
		this.meetEdge();
		final var bad = this.submit("1-abc");
		this.edge.loseUpdate = true;
		for (var i = 0; i < 4; i++) {
			this.sut.work();
		}
		assertEquals("REJECTED", this.state(bad));
		assertEquals(3, this.edge.sent());
		this.edge.loseUpdate = false;
		final var good = this.submit("1-abc");
		this.sut.work();
		assertEquals("ACTIVE", this.state(good));
	}

	@Test
	void correctsTheResultOfARestoredBackup() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		this.clock.now = this.clock.now.plus(Duration.ofDays(8));
		this.edge.change(id); // Edge applied it, and the Backend backup does not know that
		this.sut.setTypes(EdgeConfig.empty());
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertEquals(0, this.edge.sent());
	}

	@Test
	void endsWaitingUpdates() throws Exception {
		this.meetEdge();
		this.edge.connection = null;
		final var withdrawn = this.submit("1-abc");
		final var old = this.submit("1-abc");
		this.sut.withdraw("eng2", id(withdrawn));
		assertEquals("eng2", this.get(withdrawn).get("withdrawnBy").getAsString());
		assertThrows(OpenemsNamedException.class, () -> this.sut.withdraw("eng2", id(withdrawn)));
		assertThrows(OpenemsNamedException.class, () -> this.sut.withdraw("eng2", id("unknown")));
		this.clock.now = this.clock.now.plus(Duration.ofDays(7));
		this.sut.work();
		assertEquals("VALID", this.state(old));
		this.clock.now = this.clock.now.plusSeconds(1);
		final var removed = this.submit("eng2", "1-abc", "port", "1").get("updateId").getAsString();
		this.engineers.remove("eng2");
		this.edge.connection = new Object();
		this.sut.work();
		assertEquals("WITHDRAWN", this.state(withdrawn));
		assertEquals("EXPIRED", this.state(old));
		assertEquals("WITHDRAWN", this.state(removed));
		assertEquals(0, this.edge.sent());
	}

	@Test
	void neverStoresASecret() throws Exception {
		this.edge.connection = new Object();
		// Backend does not know the component types yet
		final var unknown = this.submit("eng1", "1-abc", "code", "SECRET1").get("updateId").getAsString();
		assertFalse(this.allFiles().contains("SECRET"));
		this.meetEdge();
		assertEquals("ACTIVE", this.state(unknown));

		// "Code" is marked as a password by its type only, and "apiKey" is found by its name
		for (var setting : List.of("code", "apiKey")) {
			final var id = this.submit("eng1", this.edge.active(), setting, "SECRET2").get("updateId").getAsString();
			assertFalse(this.allFiles().contains("SECRET"));
			this.sut.work();
			assertEquals("ACTIVE", this.state(id));
			assertTrue(this.edge.asked.toString().contains("SECRET2")); // Edge got the real value
		}
		this.edge.refuse = true;
		final var refused = this.submit("eng1", this.edge.active(), "apiKey", "SECRET3");
		this.sut.work();
		assertEquals("REJECTED", this.state(refused.get("updateId").getAsString()));
		this.edge.refuse = false;

		// Waiting is not possible
		final var late = this.submit("eng1", this.edge.active(), "apiKey", "SECRET4").get("updateId").getAsString();
		this.edge.connection = null;
		this.sut.work();
		assertEquals("REJECTED", this.state(late));
		final var offline = this.submit("eng1", this.edge.active(), "apiKey", "SECRET5");
		assertEquals("INVALID", offline.get("state").getAsString());
		assertTrue(offline.get("reason").getAsString().contains("online"));

		// Not after a restart, and not sent twice
		this.edge.connection = new Object();
		final var restarted = this.submit("eng1", this.edge.active(), "apiKey", "SECRET6").get("updateId").getAsString();
		this.start();
		this.sut.work();
		assertEquals("REJECTED", this.state(restarted));
		final var lost = this.submit("eng1", this.edge.active(), "apiKey", "SECRET7").get("updateId").getAsString();
		this.edge.loseUpdate = true;
		this.sut.work();
		final var sent = this.edge.sent();
		this.sut.work();
		assertEquals("REJECTED", this.state(lost));
		assertEquals(sent, this.edge.sent());

		final var everything = this.allFiles() + this.audit + this.sut.getUpdates(1000) + this.sut.getConfiguration(null);
		assertFalse(everything.contains("SECRET"));
		assertFalse(everything.contains("LEAKED"));
	}

	@Test
	void refusesWhatIsNotValid() throws Exception {
		this.meetEdge();
		for (var bad : List.of("{}", "{\"basedOn\":\"1-abc\"}", "{\"basedOn\":\"1-abc\",\"operations\":[]}",
				"{\"basedOn\":\"\",\"operations\":[]}", "{\"basedOn\":\"1-abc\",\"operations\":[1]}",
				"{\"basedOn\":\"1-abc\",\"operations\":[{\"method\":\"addAppInstance\",\"params\":{\"componentId\":\"a\",\"properties\":[]}}]}",
				params("1-abc", "apiKey", "xxx").toString(), params("1-abc", "a", "x".repeat(300_000)).toString())) {
			assertEquals("INVALID", this.sut.submit("eng1", "Name", JsonParser.parseString(bad).getAsJsonObject())
					.get("state").getAsString(), bad);
		}
		this.sut.work();
		assertEquals(0, this.edge.sent());
		assertEquals("eng1 enerosSubmitConfigUpdate FAILED INVALID", this.audit.getLast());
	}

	@Test
	void refusesAChangeThatCannotBeRecorded() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		this.auditFails = true;
		assertThrows(OpenemsNamedException.class, () -> this.submit("1-abc"));
		assertThrows(OpenemsNamedException.class, () -> this.sut.withdraw("eng1", id(id)));
		assertEquals("VALID", this.state(id));
		assertEquals(1, this.sut.getUpdates(1000).getAsJsonArray("updates").size());
	}

	@Test
	void limitsWhatItKeeps() throws Exception {
		this.meetEdge();
		this.edge.connection = null;
		for (var i = 0; i < SiteUpdates.MAX_WAITING; i++) {
			this.submit("1-abc");
		}
		assertEquals("INVALID", this.submit("eng1", "1-abc", "port", "1").get("state").getAsString());
	}

	@Test
	void readsTheHistoryAgainAfterAReplacedGateway() throws Exception {
		this.meetEdge();
		this.edge.versions.clear();
		this.edge.versions.add(JsonParser.parseString("{\"id\":\"1-new\"}").getAsJsonObject());
		this.edge.connection = new Object();
		this.sut.work();
		final var config = this.sut.getConfiguration(null);
		assertEquals("1-new", config.get("activeVersion").getAsString());
		assertEquals(2, config.getAsJsonArray("versions").size());
	}

	@Test
	void asksAgainWhenAComponentIsMissing() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		this.edge.connection = new Object();
		this.edge.leaveOut = true;
		this.sut.work();
		assertEquals("VALID", this.state(id));
		assertTrue(this.sut.hasWork());
		assertFalse(this.sut.getConfiguration(null).get("isCurrent").getAsBoolean());
		assertTrue(this.sut.getConfiguration(null).getAsJsonObject("components").has("meter0"));
		this.edge.leaveOut = false;
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));

		// A deleted component is not missing
		this.edge.change(null);
		this.edge.versions.getLast().add("changes",
				JsonParser.parseString("[{\"component\":\"meter0\",\"change\":\"deleted\"}]"));
		this.edge.leaveOut = true;
		this.edge.connection = new Object();
		this.sut.work();
		assertTrue(this.sut.getConfiguration(null).get("isCurrent").getAsBoolean());
	}

	@Test
	void doesNotWaitForAMissingComponentForever() throws Exception {
		this.meetEdge();
		final var id = this.submit("1-abc");
		this.edge.connection = new Object();
		this.edge.leaveOut = true;
		for (var i = 0; i < 4; i++) {
			this.sut.work();
		}
		assertEquals("ACTIVE", this.state(id));
	}

	@Test
	void keepsWorkingWithDamagedFiles() throws Exception {
		this.meetEdge();
		this.edge.connection = null;
		final var id = this.submit("1-abc");
		java.nio.file.Files.writeString(this.folder.resolve("updates/00000000.json"), "{\"state\":");
		java.nio.file.Files.writeString(this.folder.resolve("report.json"), "{");
		java.nio.file.Files.writeString(this.folder.resolve("versions.jsonl"), "{\"id\":\"1-abc\"}\n{\"id\":");
		this.start();
		assertThrows(OpenemsNamedException.class, () -> this.sut.getConfiguration(null));
		this.edge.connection = new Object();
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertEquals("2-abc", this.sut.getConfiguration(null).get("activeVersion").getAsString());
	}

	@Test
	void readsTheWaitingTimeOfSingleSites() {
		assertEquals(Map.of("edge0", Duration.ofDays(14)), ConfigDelivery.limits(new String[] { "edge0 = 14", "" }));
		for (var bad : List.of("edge0", "edge0=x", "edge0=0", "edge0=999")) {
			assertThrows(IllegalArgumentException.class, () -> ConfigDelivery.limits(new String[] { bad }));
		}
	}

	// ---- snapshots ----

	private JsonObject submit(Action action, String more) throws OpenemsNamedException {
		return this.sut.submit(action, "eng1", "Name",
				JsonParser.parseString("{\"basedOn\":\"1-abc\"" + more + "}").getAsJsonObject());
	}

	private static String secrets(String value) {
		return ",\"secrets\":[{\"component\":\"meter0\",\"setting\":\"Code\",\"value\":" + value + "}]";
	}

	@Test
	void exportsASnapshotAndRecordsIt() throws Exception {
		assertThrows(OpenemsNamedException.class, () -> this.sut.exportSnapshot("eng1", "Name"));
		this.meetEdge();
		final var result = this.sut.exportSnapshot("eng1", "Name").getAsJsonObject("snapshot");
		assertEquals("edge0", result.get("edgeId").getAsString());
		assertEquals(List.of("eng1 enerosExportSnapshot STARTED null", "eng1 enerosExportSnapshot SUCCEEDED 1-abc"),
				this.audit);
		this.edge.snapshot = this.edge.snapshot.replace("\"port\":502", "\"apiKey\":\"LEAKED\"");
		final var message = assertThrows(OpenemsNamedException.class, () -> this.sut.exportSnapshot("eng1", "Name"))
				.getMessage();
		assertTrue(message.contains("apiKey of meter0") && !message.contains("LEAKED"), message);
		this.auditFails = true;
		assertThrows(OpenemsNamedException.class, () -> this.sut.exportSnapshot("eng1", "Name"));
	}

	@Test
	void restoresOnlyASnapshotOfTheSameSite() throws Exception {
		this.meetEdge();
		for (var wrong : List.of(SNAPSHOT.replace("edge0", "edge1"), SNAPSHOT.replace("\"edgeId\":\"edge0\",", ""),
				SNAPSHOT.replace("\"port\":502", "\"password\":\"abc\""), "{}")) {
			assertEquals("INVALID", this.submit(Action.RESTORE_SNAPSHOT, ",\"snapshot\":" + wrong).get("state").getAsString());
		}
		final var id = this.submit(Action.RESTORE_SNAPSHOT, ",\"snapshot\":" + SNAPSHOT).get("updateId").getAsString();
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertEquals("enerosRestoreSnapshot", this.edge.lastMethod);
		assertEquals("1-abc", this.get(id).get("snapshotVersion").getAsString());
		assertEquals("eng1 enerosRestoreSnapshot SUCCEEDED ACTIVE", this.audit.getLast());
	}

	@Test
	void entersSecretsWithoutStoringThem() throws Exception {
		this.meetEdge();
		for (var wrong : List.of("\"xxx\"", "\"\"", "null", "[\"\"]")) {
			assertEquals("INVALID", this.submit(Action.ENTER_SECRETS, secrets(wrong)).get("state").getAsString());
		}
		final var id = this.submit(Action.ENTER_SECRETS, secrets("\"s3cret\"")).get("updateId").getAsString();
		assertFalse(this.allFiles().contains("s3cret"));
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertTrue(this.edge.asked.toString().contains("s3cret"));
		assertFalse(this.allFiles().contains("s3cret"));
		assertFalse(this.audit.toString().contains("s3cret"));
		assertTrue(this.audit.contains("eng1 enerosEnterSecrets STARTED meter0/Code"));
	}

	@Test
	void theseNeverWaitForASite() throws Exception {
		this.meetEdge();
		final var id = this.submit(Action.RELEASE_CONTROLLERS, "").get("updateId").getAsString();
		this.edge.connection = null;
		this.sut.work();
		assertEquals("REJECTED", this.state(id));
		assertEquals("INVALID", this.submit(Action.RELEASE_CONTROLLERS, "").get("state").getAsString());

		this.edge.connection = new Object();
		final var restarted = this.submit(Action.RELEASE_CONTROLLERS, "").get("updateId").getAsString();
		this.start();
		this.sut.work();
		assertEquals("REJECTED", this.state(restarted));
		assertEquals(0, this.edge.sent());
	}

	@Test
	void aLostReleaseIsNotSentAgain() throws Exception {
		this.meetEdge();
		this.edge.loseUpdate = true;
		final var id = this.submit(Action.RELEASE_CONTROLLERS, "").get("updateId").getAsString();
		this.sut.work();
		this.edge.loseUpdate = false;
		this.sut.work();
		assertEquals("REJECTED", this.state(id));
		assertEquals(1, this.edge.sent());

		this.edge.loseAnswer = true;
		final var applied = this.submit(Action.RELEASE_CONTROLLERS, "").get("updateId").getAsString();
		this.sut.work();
		this.edge.loseAnswer = false;
		this.sut.work();
		assertEquals("ACTIVE", this.state(applied));
	}

	// ---- templates ----

	private static JsonObject json(String text) {
		return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
	}

	@Test
	void makesATemplateAndRecordsIt() throws Exception {
		assertThrows(OpenemsNamedException.class, () -> this.sut.makeTemplate("eng1", "Name", json("{}")));
		this.meetEdge();
		final var result = this.sut.makeTemplate("eng1", "Name",
				json("{'mark':[{'component':'meter0','setting':'ip','other':1}],'more':1}"));
		assertFalse(result.getAsJsonObject("template").has("edgeId"));
		assertEquals("eng1 {\"mark\":[{\"component\":\"meter0\",\"setting\":\"ip\"}]}", this.edge.asked.getLast());
		assertEquals(List.of("eng1 enerosMakeTemplate STARTED null", "eng1 enerosMakeTemplate SUCCEEDED 7-xyz"),
				this.audit);
		this.edge.template = TEMPLATE.replace("\"port\":502", "\"apiKey\":\"LEAKED\"");
		assertFalse(assertThrows(OpenemsNamedException.class, () -> this.sut.makeTemplate("eng1", "Name", json("{}")))
				.getMessage().contains("LEAKED"));
	}

	@Test
	void loadsATemplateOfAnotherSite() throws Exception {
		this.meetEdge();
		final var value = "{\"component\":\"meter0\",\"setting\":\"%s\",\"value\":\"%s\"}";
		for (var wrong : List.of("\"template\":" + SNAPSHOT + ",\"values\":[]", "\"template\":" + TEMPLATE,
				"\"template\":" + TEMPLATE.replace("\"port\":502", "\"password\":\"abc\"") + ",\"values\":[]",
				"\"template\":" + TEMPLATE + ",\"values\":[" + value.formatted("password", "s3cret") + "]",
				"\"template\":" + TEMPLATE + ",\"values\":[" + value.formatted("ip", "http://a:s3cret@b") + "]",
				"\"template\":" + TEMPLATE + ",\"values\":[" + value.formatted("ip", "xxx") + "]")) {
			final var result = this.submit(Action.LOAD_TEMPLATE, "," + wrong);
			assertEquals("INVALID", result.get("state").getAsString(), wrong);
			assertFalse(result.toString().contains("s3cret"));
		}
		assertEquals("INVALID",
				this.submit(Action.RESTORE_SNAPSHOT, ",\"snapshot\":" + TEMPLATE).get("state").getAsString());

		final var id = this.submit(Action.LOAD_TEMPLATE,
				",\"template\":" + TEMPLATE + ",\"values\":[" + value.formatted("ip", "10.0.0.9") + "]").get("updateId")
				.getAsString();
		this.sut.work();
		assertEquals("ACTIVE", this.state(id));
		assertEquals("enerosLoadTemplate", this.edge.lastMethod);
		assertTrue(this.edge.asked.toString().contains("10.0.0.9"));
		assertEquals("7-xyz", this.get(id).get("templateVersion").getAsString());
		assertEquals("eng1 enerosLoadTemplate SUCCEEDED ACTIVE", this.audit.getLast());
	}

	@Test
	void showsTheFaultsThatEdgeReports() throws Exception {
		this.edge.fault = "[{\"component\":\"meter0\",\"setting\":\"port\",\"fault\":\"is not a number\"}]";
		this.meetEdge();
		assertEquals(this.edge.fault, this.sut.getConfiguration(null).get("faults").toString());
		assertFalse(this.sut.hasWork());
	}

	@Test
	void asksAgainUntilEdgeHasLookedForFaults() throws Exception {
		this.edge.isStarting = true;
		this.meetEdge();
		assertFalse(this.sut.getConfiguration(null).get("faultsKnown").getAsBoolean());
		assertTrue(this.sut.hasWork());
		this.edge.fault = "[{\"component\":\"meter0\"}]";
		this.sut.work();
		assertEquals(this.edge.fault, this.sut.getConfiguration(null).get("faults").toString());
		assertTrue(this.sut.getConfiguration(null).get("faultsKnown").getAsBoolean());
		assertFalse(this.sut.hasWork());
	}
}
