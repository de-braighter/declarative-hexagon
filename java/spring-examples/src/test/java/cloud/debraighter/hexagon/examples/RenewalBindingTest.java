package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.generator.Generator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static cloud.debraighter.hexagon.examples.RuleExampleData.RENEWAL;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.*;

/** The complete renewal decisions are selected and supplied by Weave in both implementation paths. */
class RenewalBindingTest {
  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void renewalUsesStoredTermsAndComposedDecision(String mode) throws Exception {
    String database = "jdbc:h2:mem:renewal-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=15000";
    String weave = Files.readString(RENEWAL.resolve("weave.yaml"));
    String rules = Files.readString(RENEWAL.resolve("rules.yaml"));
    List<String> contracts = new ArrayList<>();
    try (var app = application(mode, "register", weave, rules, database)) {
      Http http = app.http();
      expect(http, "POST", "/contracts", proposal(61, true), 422);
      for (int i = 0; i < 9; i++) contracts.add(register(http));
    }

    // Simulate existing agreement rows whose business fields have been migrated but which lack a private revision.
    try (var connection = DriverManager.getConnection(database, "sa", "");
         var statement = connection.createStatement()) {
      statement.execute("alter table \"contracts\" drop column \"__hexagon_revision\"");
    }
    try (var app = application(mode, "ten", weave, rules, database)) {
      Http http = app.http();
      String path = contracts.get(0);
      JsonNode before = read(http, path);
      expect(http, "PUT", path, proposal(60, true), 422);
      expect(http, "PUT", path, proposal(48, false), 422);
      expect(http, "PUT", path, proposal(48, true).put("previousMonths", 48), 400);
      expect(http, "PUT", path, proposal(48, true).put("operation", "Amend"), 400);
      expect(http, "PUT", "/contracts/missing", proposal(48, true), 404);
      assertEquals(before, read(http, path));
      expect(http, "PUT", path, forged(proposal(48, true)), 200);
      JsonNode approved = read(http, path);
      assertEquals(48, approved.required("months").asInt());
      assertManaged(approved, 9000, 9000, 10);
      assertFalse(approved.has("__hexagon_revision"));
      String approvedRevision = revision(database, path);
      // Without the prior price cap this quote would be accepted: 100.00 net and 25% margin.
      expect(http, "PUT", path, proposal(48, true).put("years", 4), 422);
      assertEquals(approved, read(http, path));
      assertEquals(approvedRevision, revision(database, path));
    }

    for (int discount : List.of(15, 20)) {
      String changed = rules.replace("10 if creditOK", discount + " if creditOK");
      assertNotEquals(rules, changed);
      String name = discount == 15 ? "fifteen" : "twenty";
      try (var app = application(mode, name, weave, changed, database)) {
        Http http = app.http();
        String path = contracts.get(discount == 15 ? 1 : 2);
        JsonNode before = read(http, path);
        String beforeRevision = revision(database, path);
        expect(http, "PUT", path, proposal(48, true), 422);
        assertEquals(before, read(http, path));
        assertEquals(beforeRevision, revision(database, path));
        // A shorter customer history disables the discount. The same rule graph now accepts.
        expect(http, "PUT", path, proposal(48, true).put("years", 4), 200);
        assertEquals(48, read(http, path).required("months").asInt());
        assertManaged(read(http, path), 10000, 10000, 0);
      }
    }

    // A change in one fixed Weave fact selects amendment policy in the same graph.
    try (var app = application(mode, "amend", weave.replace("operation: Renew", "operation: Amend"), rules, database)) {
      Http http = app.http();
      String path = contracts.get(3);
      expect(http, "PUT", path, proposal(60, true).put("title", "Renamed"), 200);
      JsonNode kept = read(http, path);
      assertEquals(60, kept.required("months").asInt());
      expect(http, "PUT", path, proposal(54, true), 422);
      assertEquals(kept, read(http, path));
      expect(http, "PUT", path, proposal(48, true), 200);
      expect(http, "PUT", path, proposal(60, true), 422);

      concurrentChange(http, contracts.get(4), database, "terms");
      concurrentChange(http, contracts.get(5), database, "revision");
      concurrentChange(http, contracts.get(8), database, "output");
    }

    // Only the output binding changes. The same accepted assessment retains the original price cap.
    String retain = weave.replace("priceCapCents: assessment.quote.netCents", "priceCapCents: previousCapCents");
    assertNotEquals(weave, retain);
    try (var app = application(mode, "retain", retain, rules, database)) {
      Http http = app.http();
      String path = contracts.get(6);
      expect(http, "PUT", path, proposal(48, true), 200);
      assertManaged(read(http, path), 9000, 10000, 10);
      expect(http, "PUT", path, proposal(48, true).put("years", 4), 200);
      assertManaged(read(http, path), 10000, 10000, 0);
    }

    // The result is a valid integer but violates the managed field's positive-price constraint.
    String invalidOutput = weave.replace("priceCapCents: assessment.quote.netCents",
        "priceCapCents: assessment.instructions.reviewCents");
    assertNotEquals(weave, invalidOutput);
    try (var app = application(mode, "invalidoutput", invalidOutput, rules, database)) {
      Http http = app.http();
      String path = contracts.get(7);
      JsonNode before = read(http, path);
      String beforeRevision = revision(database, path);
      expect(http, "PUT", path, proposal(60, true), 422);
      expect(http, "PUT", path, proposal(48, true), 500);
      assertEquals(before, read(http, path));
      assertEquals(beforeRevision, revision(database, path));
      register(http);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void approvedInputsCannotChangeInTheStoreHook(String mode) throws Exception {
    String database = "jdbc:h2:mem:mutation-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    String weave = Files.readString(RENEWAL.resolve("weave.yaml"))
        .replace("    hooks:\n", "    hooks:\n      driven.beforeUpdate: normalizeProposal\n      driven.beforeCreate: normalizeProposal\n");
    Path file = fixture("mutation", weave, Files.readString(RENEWAL.resolve("rules.yaml")));
    try (var app = RenewalApplication.start(mode, file, database, file.resolveSibling("mutatingapp"), true)) {
      Http http = app.http();
      long beforeCreate = rowCount(database);
      expect(http, "POST", "/contracts", proposal(60, true).put("title", "change-output"), 409);
      assertEquals(beforeCreate, rowCount(database));
      String path = register(http);
      JsonNode before = read(http, path);
      expect(http, "PUT", path, proposal(48, true).put("title", "change-approved"), 409);
      assertEquals(before, read(http, path));
      expect(http, "PUT", path, proposal(48, true).put("title", "change-output"), 409);
      assertEquals(before, read(http, path));
      expect(http, "PUT", path, proposal(48, true), 200);
      JsonNode after = read(http, path);
      assertEquals(48, after.required("months").asInt());
      assertEquals("Normalized", after.required("title").asText());
      assertManaged(after, 9000, 9000, 10);
    }
  }

  @Test
  void invalidBindingsStopBothExecutionPathsBeforeServing() throws Exception {
    String weave = Files.readString(RENEWAL.resolve("weave.yaml"));
    String rules = Files.readString(RENEWAL.resolve("rules.yaml"));
    List<String> invalid = List.of(
        weave.replace("context.operation", "context.missing"),
        weave.replace("operation: Renew", "operation: invalid"),
        weave.replace("previousMonths: stored.months", "previousMonths: stored.title"),
        weave.replace("months: proposed.months,", "months: stored.months,"),
        weave.replace("composition: protectedRenewal", "composition: renewal"),
        weave.replace("composition: protectedRenewal", "composition: missing"),
        weave.replace("composition: protectedRenewal", "rule: registerTerm\n        composition: protectedRenewal"),
        weave.replace("          signed: proposed.signed\n", ""),
        weave.replace("  /contracts:\n", "  /contracts:\n    usecase: custom\n"),
        weave.replace("  /contracts:\n", "  /contracts:\n    columns: {title: __HEXAGON_REVISION}\n"),
        weave.replace("    hooks:\n", "    hooks:\n      driven.beforeRead: readId\n"),
        weave.replace("    hooks:\n", "    hooks:\n      driven.afterRead: readItem\n"),
        weave.replace("allow: allowed", "allow: nonexistent"),
        weave.replace("agreedNetCents: assessment.quote.netCents", "months: assessment.quote.netCents"),
        weave.replace("agreedNetCents: assessment.quote.netCents", "id: assessment.quote.netCents"),
        weave.replace("agreedNetCents: assessment.quote.netCents", "agreedNetCents: assessment.instructions.decision"),
        weave.replace("agreedNetCents: assessment.quote.netCents", "agreedNetCents: assessment.quote.unknown"),
        weave.replace("          priceCapCents: netCents\n", ""));
    String database = "jdbc:h2:mem:invalid-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    for (int i = 0; i < invalid.size(); i++) {
      Path file = fixture("invalid" + i, invalid.get(i), rules);
      assertThrows(IllegalArgumentException.class, () -> Weaver.weave(file, RenewalApplication.registry(database)));
      for (boolean slim : List.of(false, true)) {
        Path target = file.resolveSibling(slim ? "slim" : "readable");
        assertThrows(IllegalArgumentException.class, () -> Generator.generate(slim, file, "org.example.invalid", target));
        assertFalse(Files.exists(target));
      }
    }
    Path incompatibleEnum = fixture("enum", weave, rules);
    Path enumApi = incompatibleEnum.resolveSibling("openapi.yaml");
    Files.writeString(enumApi, Files.readString(enumApi)
        .replace("enum: &routes [Accept, Review, Decline], readOnly: true", "enum: [Accept], readOnly: true")
        .replaceFirst("enum: \\*routes", "enum: &routes [Accept, Review, Decline]"));
    var enumError = assertThrows(IllegalArgumentException.class,
        () -> Weaver.weave(incompatibleEnum, RenewalApplication.registry(database)));
    assertTrue(enumError.getMessage().contains("outside the output enumeration"), enumError::getMessage);
    assertThrows(IllegalArgumentException.class, () -> Generator.generate(false, incompatibleEnum,
        "org.example.incompatible", incompatibleEnum.resolveSibling("readable")));
    Path aliased = fixture("alias", weave + "  /alias: {table: contracts}\n", rules);
    Path api = aliased.resolveSibling("openapi.yaml");
    Files.writeString(api, Files.readString(api).replace("paths:\n", """
        paths:
          /alias/{id}:
            parameters:
              - { name: id, in: path, required: true, schema: { type: string } }
            get:
              responses:
                "200": { $ref: "#/components/responses/Contract" }
        """));
    var declarations = Declarations.read(aliased);
    assertTrue(declarations.problems().stream().anyMatch(problem -> problem.contains("Revision-protected table 'contracts'")),
        declarations.problems().toString());
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(aliased, RenewalApplication.registry(database)));
    assertTrue(error.getMessage().contains("Revision-protected table 'contracts'"), error::getMessage);
    try (var connection = DriverManager.getConnection(database, "sa", "");
         var statement = connection.createStatement();
         var rows = statement.executeQuery("select count(*) from information_schema.tables where table_name = 'contracts'")) {
      assertTrue(rows.next());
      assertEquals(0, rows.getInt(1));
    }
    for (boolean slim : List.of(false, true)) {
      Path target = aliased.resolveSibling(slim ? "slim" : "readable");
      assertThrows(IllegalArgumentException.class, () -> Generator.generate(slim, aliased, "org.example.alias", target));
      assertFalse(Files.exists(target));
    }
  }

  private RenewalApplication application(String mode, String name, String weave, String rules, String database) throws Exception {
    Path file = fixture(name, weave, rules);
    return RenewalApplication.start(mode, file, database, file.resolveSibling(name + "app"));
  }

  private Path fixture(String name, String weave, String rules) throws Exception {
    Path folder = Files.createDirectory(directory.resolve(name));
    Files.copy(RENEWAL.resolve("openapi.yaml"), folder.resolve("openapi.yaml"));
    Files.copy(RENEWAL.resolve("compositions.yaml"), folder.resolve("compositions.yaml"));
    Files.writeString(folder.resolve("rules.yaml"), rules);
    return Files.writeString(folder.resolve("weave.yaml"), weave);
  }

  private static ObjectNode proposal(int months, boolean signed) {
    return JSON.createObjectNode().put("title", "Support").put("months", months)
        .put("score", 70).put("overdueDays", 30).put("years", 5)
        .put("listCents", 10000).put("costCents", 7500).put("signed", signed);
  }

  private static String register(Http http) throws Exception {
    JsonNode created = expect(http, "POST", "/contracts", forged(proposal(60, true)), 201);
    assertManaged(created, 10000, 10000, 0);
    return "/contracts/" + created.required("id").asText();
  }

  private static ObjectNode forged(ObjectNode proposal) {
    return proposal.put("agreedNetCents", 1).put("priceCapCents", 1).put("discountPct", -1)
        .put("decision", "Unknown").put("activated", "not a boolean");
  }

  private static void assertManaged(JsonNode row, int netCents, int priceCapCents, int discount) {
    assertEquals(netCents, row.required("agreedNetCents").asInt());
    assertEquals(priceCapCents, row.required("priceCapCents").asInt());
    assertEquals(discount, row.required("discountPct").asInt());
    assertEquals("Accept", row.required("decision").asText());
    assertTrue(row.required("activated").asBoolean());
  }

  private static String revision(String database, String path) throws Exception {
    try (var connection = DriverManager.getConnection(database, "sa", "");
         var statement = connection.prepareStatement("select \"__hexagon_revision\" from \"contracts\" where \"id\" = ?")) {
      statement.setString(1, path.substring(path.lastIndexOf('/') + 1));
      try (var rows = statement.executeQuery()) {
        assertTrue(rows.next());
        return rows.getString(1);
      }
    }
  }

  private static long rowCount(String database) throws Exception {
    try (var connection = DriverManager.getConnection(database, "sa", "");
         var statement = connection.createStatement();
         var rows = statement.executeQuery("select count(*) from \"contracts\"")) {
      assertTrue(rows.next());
      return rows.getLong(1);
    }
  }

  private static JsonNode read(Http http, String path) throws Exception {
    return expect(http, "GET", path, null, 200);
  }

  private static JsonNode expect(Http http, String method, String path, JsonNode body, int status) throws Exception {
    var response = http.send(method, path, body);
    assertEquals(status, response.status(), () -> method + " " + path + ": " + response.body());
    return response.body();
  }

  /** The competing transaction holds the row until the approved request reaches its conditional write. */
  private static void concurrentChange(Http http, String path, String database, String kind) throws Exception {
    boolean changeTerms = kind.equals("terms");
    boolean changeOutput = kind.equals("output");
    String id = path.substring(path.lastIndexOf('/') + 1);
    String winningRevision = UUID.randomUUID().toString();
    try (Connection writer = DriverManager.getConnection(database, "sa", "");
        Connection monitor = DriverManager.getConnection(database, "sa", "");
        var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
      writer.setAutoCommit(false);
      try (var change = writer.prepareStatement("""
          update "contracts" set "months" = ?, "title" = ?, "price_cap_cents" = ?, "__hexagon_revision" = ? where "id" = ?
          """)) {
        change.setInt(1, changeTerms ? 48 : 60);
        change.setString(2, changeTerms ? "Concurrent winner" : "Support");
        change.setInt(3, changeOutput ? 8500 : 10000);
        change.setString(4, winningRevision);
        change.setString(5, id);
        assertEquals(1, change.executeUpdate());
      }

      var request = tasks.submit(() -> http.send("PUT", path, proposal(60, true).put("title", "Delayed amendment")));
      try {
        awaitBlocked(monitor);
        writer.commit();
      } finally {
        writer.rollback();
      }
      var result = request.get(20, TimeUnit.SECONDS);
      assertEquals(409, result.status(), () -> result.body().toString());
      JsonNode row = read(http, path);
      assertEquals(changeTerms ? 48 : 60, row.required("months").asInt());
      assertEquals(changeTerms ? "Concurrent winner" : "Support", row.required("title").asText());
      assertManaged(row, 10000, changeOutput ? 8500 : 10000, 0);
      assertEquals(winningRevision, revision(database, path));
      if (changeTerms || changeOutput) expect(http, "PUT", path, proposal(60, true), 422);
    }
  }

  private static void awaitBlocked(Connection monitor) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
    try (var statement = monitor.createStatement()) {
      while (System.nanoTime() < deadline) {
        try (var rows = statement.executeQuery("select count(*) from information_schema.sessions where blocker_id is not null")) {
          assertTrue(rows.next());
          if (rows.getInt(1) > 0) return;
        }
        Thread.sleep(20);
      }
    }
    fail("The approved request did not reach a blocked database write");
  }
}
