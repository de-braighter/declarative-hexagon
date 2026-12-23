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
    String legacy = weave.substring(0, weave.indexOf("      activateRenewal:\n"))
        .replace("usecase.beforeUpdate: activateRenewal", "usecase.beforeUpdate: registerAgreement");
    List<String> contracts = new ArrayList<>();
    try (var app = application(mode, "legacy", legacy, rules, database)) {
      Http http = app.http();
      expect(http, "POST", "/contracts", proposal(61, true), 422);
      for (int i = 0; i < 6; i++) contracts.add(register(http));
    }

    // The previous release created rows without a private revision. The new release uses those rows directly.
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
      expect(http, "PUT", path, proposal(48, true), 200);
      assertEquals(48, read(http, path).required("months").asInt());
      assertFalse(read(http, path).has("__hexagon_revision"));
    }

    for (int discount : List.of(15, 20)) {
      String changed = rules.replace("10 if creditOK", discount + " if creditOK");
      assertNotEquals(rules, changed);
      String name = discount == 15 ? "fifteen" : "twenty";
      try (var app = application(mode, name, weave, changed, database)) {
        Http http = app.http();
        String path = contracts.get(discount == 15 ? 1 : 2);
        JsonNode before = read(http, path);
        expect(http, "PUT", path, proposal(48, true), 422);
        assertEquals(before, read(http, path));
        // A shorter customer history disables the discount. The same rule graph now accepts.
        expect(http, "PUT", path, proposal(48, true).put("years", 4), 200);
        assertEquals(48, read(http, path).required("months").asInt());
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

      concurrentChange(http, contracts.get(4), database, true);
      concurrentChange(http, contracts.get(5), database, false);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void approvedInputsCannotChangeInTheStoreHook(String mode) throws Exception {
    String database = "jdbc:h2:mem:mutation-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    String weave = Files.readString(RENEWAL.resolve("weave.yaml"))
        .replace("    hooks:\n", "    hooks:\n      driven.beforeUpdate: normalizeProposal\n");
    Path file = fixture("mutation", weave, Files.readString(RENEWAL.resolve("rules.yaml")));
    try (var app = RenewalApplication.start(mode, file, database, file.resolveSibling("mutatingapp"), true)) {
      Http http = app.http();
      String path = register(http);
      JsonNode before = read(http, path);
      expect(http, "PUT", path, proposal(48, true).put("title", "change-approved"), 409);
      assertEquals(before, read(http, path));
      expect(http, "PUT", path, proposal(48, true), 200);
      JsonNode after = read(http, path);
      assertEquals(48, after.required("months").asInt());
      assertEquals("Normalized", after.required("title").asText());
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
        weave.replace("months: proposed.months}", "months: stored.months}"),
        weave.replace("composition: activation", "composition: renewal"),
        weave.replace("composition: activation", "composition: missing"),
        weave.replace("composition: activation", "rule: registerTerm\n        composition: activation"),
        weave.replace("          signed: proposed.signed\n", ""),
        weave.replace("  /contracts:\n", "  /contracts:\n    usecase: custom\n"),
        weave.replace("  /contracts:\n", "  /contracts:\n    columns: {title: __HEXAGON_REVISION}\n"),
        weave.replace("    hooks:\n", "    hooks:\n      driven.beforeRead: readId\n"),
        weave.replace("    hooks:\n", "    hooks:\n      driven.afterRead: readItem\n"));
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
    return "/contracts/" + expect(http, "POST", "/contracts", proposal(60, true), 201).required("id").asText();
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
  private static void concurrentChange(Http http, String path, String database, boolean changeTerms) throws Exception {
    String id = path.substring(path.lastIndexOf('/') + 1);
    try (Connection writer = DriverManager.getConnection(database, "sa", "");
        Connection monitor = DriverManager.getConnection(database, "sa", "");
        var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
      writer.setAutoCommit(false);
      try (var change = writer.prepareStatement("""
          update "contracts" set "months" = ?, "title" = ?, "__hexagon_revision" = ? where "id" = ?
          """)) {
        change.setInt(1, changeTerms ? 48 : 60);
        change.setString(2, changeTerms ? "Concurrent winner" : "Support");
        change.setString(3, UUID.randomUUID().toString());
        change.setString(4, id);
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
      if (changeTerms) expect(http, "PUT", path, proposal(60, true), 422);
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
