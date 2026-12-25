package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.OwnTables;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.ds.PGSimpleDataSource;

/** A contract changes, and the data of before is there: it follows, or the application does not start. */
class MigrationTest {
  @TempDir Path directory;
  private String address;
  private String said;

  /** The properties of a schema, and whether an item has a tag. */
  private static final class Version {
    final Map<String, String> requests = new LinkedHashMap<>(Map.of(
        "title", "{ type: string }", "days", "{ type: integer }",
        "status", "{ type: string, enum: [open, waiting, done], default: open }", "note", "{ type: string }"));
    final Map<String, String> people = new LinkedHashMap<>(Map.of("name", "{ type: string }"));
    final List<String> required = new ArrayList<>(List.of("title"));
    String path = "/requests";
    boolean tagged;
    String migrations = "";
    String idColumn = "id";

    Version with(String property, String schema) {
      requests.put(property, schema);
      return this;
    }

    Version without(String property) {
      requests.remove(property);
      return this;
    }

    Version requires(String property) {
      required.add(property);
      return this;
    }

    Version at(String path) {
      this.path = path;
      return this;
    }

    Version withoutPeople() {
      people.clear();
      return this;
    }

    Version tagged() {
      tagged = true;
      return this;
    }

    Version migrations(String... entries) {
      migrations = String.join("\n", entries) + "\n";
      return this;
    }

    Version idIn(String column) {
      idColumn = column;
      return this;
    }

    /** Returns the weave file. */
    Path write(Path directory) throws IOException {
      Files.writeString(directory.resolve("openapi.yaml"), contract());
      Files.writeString(directory.resolve("migrations.yaml"), migrations);
      return Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nmigrations: migrations.yaml\nresources: { "
          + path + ": { columns: { id: " + idColumn + " } }" + (people.isEmpty() ? "" : ", /people: {}") + " }\n");
    }

    private String contract() {
      String paths = paths(path, "Request", tagged) + (people.isEmpty() ? "" : paths("/people", "Person", false));
      String schemas = schema("Request", requests, required) + (people.isEmpty() ? "" : schema("Person", people, List.of("name")));
      return "openapi: 3.1.0\ninfo: { title: Requests, version: 1.0.0 }\npaths:\n" + paths + "components:\n  schemas:\n" + schemas;
    }

    private static String schema(String name, Map<String, String> properties, List<String> required) {
      StringBuilder lines = new StringBuilder("    " + name + ":\n      type: object\n      required: [id, "
          + String.join(", ", required) + "]\n      properties:\n        id: { type: string, readOnly: true }\n");
      properties.forEach((property, schema) -> lines.append("        " + property + ": " + schema + "\n"));
      return lines.toString();
    }

    private static String paths(String path, String name, boolean tagged) {
      String headers = tagged ? "headers: { ETag: { schema: { type: string } } }, " : "";
      String match = tagged ? "\n      parameters: [ { name: If-Match, in: header, required: true, schema: { type: string } } ]" : "";
      return """
            PATH:
              get: { responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/NAME" } } } } } } }
              post:
                requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/NAME" } } } }
                responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/NAME" } } } } }
            PATH/{id}:
              parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
              get: { responses: { "200": { HEADERSdescription: OK, content: { application/json: { schema: { $ref: "#/components/schemas/NAME" } } } } } }
              put:MATCH
                requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/NAME" } } } }
                responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/NAME" } } } } }
          """.replace("PATH", path).replace("NAME", name).replace("HEADERS", headers).replace("MATCH", match);
    }
  }

  private static Version version() {
    return new Version();
  }

  static Stream<String> databases() {
    return LastingTest.databases();
  }

  private void begin(String kind) {
    address = kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
  }

  private Server start(Version version) throws Exception {
    return start(version.write(directory));
  }

  private Server start(Path weave) throws Exception {
    PrintStream console = System.out;
    ByteArrayOutputStream heard = new ByteArrayOutputStream();
    System.setOut(new PrintStream(heard, true, StandardCharsets.UTF_8));
    try {
      return Start.start(weave, 0, address, new InMemoryBroker());
    } finally {
      System.setOut(console);
      said = heard.toString(StandardCharsets.UTF_8);
    }
  }

  /** Starts, and stops again. Returns the items of the first resource by title or name. */
  private Map<String, JsonNode> run(Version version) throws Exception {
    try (Server server = start(version)) {
      return items(server, version.path);
    }
  }

  private static Map<String, JsonNode> items(Server server, String path) throws Exception {
    Map<String, JsonNode> items = new TreeMap<>();
    new Http(server.uri()).send("GET", path, "").body()
        .forEach(item -> items.put(item.path(item.has("name") ? "name" : "title").asText(), item));
    return items;
  }

  /** The first version with rows in both tables. */
  private void given(String kind) throws Exception {
    begin(kind);
    given(version());
  }

  private void given(Version version) throws Exception {
    try (Server server = start(version)) {
      Http http = new Http(server.uri());
      for (String request : List.of("{\"title\":\"Alps\",\"days\":3,\"status\":\"waiting\",\"note\":\"by train\"}",
          "{\"title\":\"Sea\",\"days\":10,\"status\":\"open\"}", "{\"title\":\"Home\",\"status\":\"done\",\"note\":\"quiet\"}")) {
        assertEquals(201, http.send("POST", version.path, request).status());
      }
      assertEquals(201, http.send("POST", "/people", "{\"name\":\"Ada\"}").status());
    }
  }

  /** Refused with these words, and nothing in the database is different. */
  private String refused(Version version, String... words) throws Exception {
    String before = dump();
    String message = assertThrows(IllegalArgumentException.class, () -> start(version).close()).getMessage();
    for (String word : words) assertTrue(message.contains(word), () -> word + " is missing in: " + message);
    assertEquals(before, dump(), "a refusal changes nothing");
    return message;
  }

  /** Every table with its columns and rows, in an order that does not depend on what has happened. */
  private String dump() throws Exception {
    try (Connection connection = DriverManager.getConnection(address)) {
      StringBuilder all = new StringBuilder();
      for (String table : names(connection, "select table_name from information_schema.tables where table_schema = '"
          + connection.getSchema() + "'")) {
        all.append(table).append('\n');
        var columns = names(connection, "select column_name from information_schema.columns where table_schema = '"
            + connection.getSchema() + "' and table_name = '" + table + "'");
        TreeSet<String> rows = new TreeSet<>();
        try (var statement = connection.createStatement(); var found = statement.executeQuery("select * from \"" + table + "\"")) {
          while (found.next()) {
            StringBuilder row = new StringBuilder();
            for (String column : columns) row.append(' ').append(column).append('=').append(found.getString(column));
            rows.add(row.toString());
          }
        }
        rows.forEach(row -> all.append(row).append('\n'));
        all.append(columns).append('\n');
      }
      return all.toString();
    }
  }

  private static TreeSet<String> names(Connection connection, String sql) throws Exception {
    TreeSet<String> names = new TreeSet<>();
    try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
      while (rows.next()) names.add(rows.getString(1));
    }
    return names;
  }

  @Test
  void mistakesShowWithoutADatabase() throws Exception {
    Version version = version().with("status", "{ type: string, enum: [open, done] }").requires("days").migrations(
        "1: { delete: [requests.note] }",
        "2: { rename: { requests.length: duration } }",
        "3: { fill: { requests.days: long } }",
        "4: { values: { requests.days: { a: b } } }",
        "5: { fill: { days: 1 } }",
        "6: { values: { requests.status: { waiting: opened } } }",
        "7: { drop: [requests.days] }",
        "8: { rename: { requests.a: note, requests.b: note } }",
        "9: { drop: [requests.note], keep: [requests.note] }",
        "10: { fill: { leaves.days: 1 } }",
        "11: { rename: { __hexagon_columns: mine } }");
    address = "never";
    String message = assertThrows(IllegalArgumentException.class, () -> start(version)).getMessage();
    for (String part : List.of("property 'delete' is not defined", "there is no column requests.duration",
        "requests.days has the type integer, and 'long' has the type string", "and values are for texts", "property 'days' name is not valid",
        "the contract does not know 'opened' for requests.status", "drops requests.days, but the contract requires it",
        "two names become requests.note", "drops and keeps requests.note", "there is no table 'leaves'",
        "property '__hexagon_columns' name is not valid")) {
      assertTrue(message.contains(part), () -> part + " is missing in: " + message);
    }
  }

  private static List<String> values(Map<String, JsonNode> items, String property) {
    return items.values().stream().map(item -> item.has(property) ? item.get(property).asText() : "-").toList();
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aNewOptionalPropertyIsEmpty(String kind) throws Exception {
    given(kind);
    assertEquals(List.of("-", "-", "-"), values(run(version().with("place", "{ type: string }")), "place"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aNewRequiredPropertyTakesItsDefaultOrAsks(String kind) throws Exception {
    given(kind);
    Version urgent = version().with("priority", "{ type: integer }").requires("priority");
    refused(urgent, "/requests: 3 rows in the database", "priority");
    refused(version().with("priority", "{ type: string }").requires("priority")
        .migrations("say it: { fill: { requests.priority: 5 } }"), "requests.priority has the type string, and '5' has the type integer");
    assertEquals(List.of("5", "5", "5"), values(run(urgent.migrations("say it: { fill: { requests.priority: 5 } }")), "priority"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aDefaultNeedsNoWord(String kind) throws Exception {
    given(kind);
    assertEquals(List.of("low", "low", "low"),
        values(run(version().with("priority", "{ type: string, default: low }").requires("priority")), "priority"));
  }

  private static final String LINES = "{ type: array, items: { type: object, required: [sku], additionalProperties: false,"
      + " properties: { sku: { type: string }, colour: { type: string } } } }";

  /** Three requests, two of them with lines. */
  private void givenLines(String kind) throws Exception {
    given(kind);
    try (Server server = start(version().with("lines", LINES))) {
      for (String lines : List.of("{\"title\":\"Zoo\",\"lines\":[{\"sku\":\"A\",\"colour\":\"red\"},{\"sku\":\"B\",\"colour\":\"blue\"}]}", "{\"title\":\"Zug\",\"lines\":[]}")) {
        assertEquals(201, new Http(server.uri()).send("POST", "/requests", lines).status());
      }
    }
  }

  private static List<String> texts(Map<String, JsonNode> items, String property) {
    return items.values().stream().map(item -> item.has(property) ? item.get(property).toString() : "-").toList();
  }

  private static final String TWO = "[{\"sku\":\"A\",\"colour\":\"red\"},{\"sku\":\"B\",\"colour\":\"blue\"}]";

  @ParameterizedTest
  @MethodSource("databases")
  void aListFollowsTheContractAsAWhole(String kind) throws Exception {
    givenLines(kind);
    assertEquals(List.of("-", "-", "-", TWO, "[]"), texts(run(version().with("lines", LINES)), "lines"));
    refused(version().with("lines", "{ type: string }"), "The column requests.lines has the type array, and the contract asks for string");
    refused(version().with("lines", LINES.replace("[sku]", "[sku, size]").replace("colour", "size")), "1 row in the database",
        "/lines/*: required property 'size'", "No entry of the migrations reaches inside a list");
    refused(version().with("note", LINES), "The column requests.note has the type string, and the contract asks for array");
    refused(version().with("positions", LINES), "requests.lines", "requests.positions", "rename");
    assertEquals(List.of("-", "-", "-", TWO, "[]"), texts(run(version().with("lines", LINES.replace(", colour: { type: string }", ""))), "lines"));
    assertTrue(said.contains("1 row in the database: /lines/*") && said.contains("colour"), said);
    assertEquals(List.of("-", "-", "-", TWO, "[]"), texts(run(version().with("positions", LINES)
        .migrations("say it: { rename: { requests.lines: positions } }")), "positions"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aNewRequiredListIsFilled(String kind) throws Exception {
    given(kind);
    refused(version().with("lines", LINES).requires("lines"), "3 rows in the database", "lines");
    refused(version().with("lines", LINES).migrations("say it: { fill: { requests.lines: none } }"),
        "requests.lines has the type array, and 'none' has the type string");
    refused(version().with("title", "{ type: string }").migrations("say it: { fill: { requests.note: [ 1 ] } }"),
        "requests.note has the type string, and '[1]' has the type array");
    assertEquals(List.of("[]", "[]", "[]"),
        texts(run(version().with("lines", LINES.replace("{ type: array,", "{ type: array, default: [],")).requires("lines")), "lines"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void anEntryFillsAList(String kind) throws Exception {
    given(kind);
    assertEquals(List.of("[{\"sku\":\"A\"}]", "[{\"sku\":\"A\"}]", "[{\"sku\":\"A\"}]"), texts(run(version().with("lines", LINES).requires("lines")
        .migrations("say it: { fill: { requests.lines: [ { sku: A } ] } }")), "lines"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aWholeNumberMayBecomeANumberAndNothingElse(String kind) throws Exception {
    given(kind);
    refused(version().with("days", "{ type: string }"), "The column requests.days has the type integer, and the contract asks for string");
    Version wide = version().with("days", "{ type: number }");
    try (Server server = start(wide)) {
      assertEquals(List.of("3", "-", "10"), values(items(server, "/requests"), "days"));
      assertEquals(201, new Http(server.uri()).send("POST", "/requests", "{\"title\":\"Zoo\",\"days\":2.5}").status());
    }
    assertEquals(List.of("3", "-", "10", "2.5"), values(run(wide), "days"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void whatTheContractGivesUpStaysAndComesBackOnlyOnAWord(String kind) throws Exception {
    given(kind);
    run(version().without("note"));
    assertTrue(said.contains("The contract no longer knows the column requests.note. Its data stays"), said);
    assertTrue(dump().contains("note=by train"));
    refused(version(), "The contract knows requests.note again, and the database still holds 2 rows from before");
    if (kind.equals("file")) Files.copy(directory.resolve("data.mv.db"), directory.resolve("other.mv.db"));
    assertEquals(List.of("by train", "quiet", "-"), values(run(version().migrations("again: { keep: [requests.note] }")), "note"));
    if (!kind.equals("file")) return;
    address = address.replace("data", "other");
    assertEquals(List.of("-", "-", "-"), values(run(version().migrations("again: { drop: [requests.note] }")), "note"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void droppedDataDoesNotComeBack(String kind) throws Exception {
    given(kind);
    run(version().without("note"));
    assertEquals(List.of("-", "-", "-"), values(run(version().migrations("again: { drop: [requests.note] }")), "note"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aNewNameIsARenameOnlyOnAWord(String kind) throws Exception {
    given(kind);
    Version renamed = version().without("days").with("duration", "{ type: integer }");
    refused(renamed, "requests.days", "requests.duration", "{ rename: { requests.days: duration } } or { keep: [requests.days] }");
    assertEquals(List.of("3", "-", "10"),
        values(run(renamed.migrations("shorter: { rename: { requests.days: duration } }")), "duration"));
    assertFalse(dump().contains(" days="));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void whatIsNotARenameStays(String kind) throws Exception {
    given(kind);
    Version other = version().without("days").with("duration", "{ type: integer }").migrations("other: { keep: [requests.days] }");
    assertEquals(List.of("-", "-", "-"), values(run(other), "duration"));
    assertEquals(List.of("-", "-", "-"), values(run(other), "duration"), "the second start asks nothing either");
    assertTrue(dump().contains("days=10"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aResourceMayTakeAnotherName(String kind) throws Exception {
    given(kind);
    refused(version().at("/leaves"), "no longer knows the table requests", "leaves", "{ rename: { requests: leaves } }");
    assertEquals(List.of("3", "-", "10"),
        values(run(version().at("/leaves").migrations("leaves: { rename: { requests: leaves } }")), "days"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aResourceMayGo(String kind) throws Exception {
    given(kind);
    run(version().withoutPeople());
    assertTrue(said.contains("no longer knows the table 'people'"), said);
    assertTrue(dump().contains("name=Ada"));
    refused(version(), "The contract knows people again, and the database still holds 1 row from before");
    run(version().withoutPeople().migrations("alone: { drop: [people] }"));
    // The words of an entry that has run name the table by its old name, and stay; nothing else may.
    String withoutWords = dump().replaceAll("(?mi)^.* words=.*$", "");
    assertFalse(withoutWords.contains("people"), withoutWords);
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aResourceMayCome(String kind) throws Exception {
    begin(kind);
    run(version().withoutPeople());
    try (Server server = start(version())) {
      assertEquals(201, new Http(server.uri()).send("POST", "/people", "{\"name\":\"Ada\"}").status());
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aWordOfAListMayGoWhenNobodyUsesItAnyMore(String kind) throws Exception {
    given(kind);
    Version fewer = version().with("status", "{ type: string, enum: [open, done], default: open }");
    refused(fewer, "/requests: 1 row in the database", "status");
    assertEquals(List.of("open", "done", "open"),
        values(run(fewer.migrations("nobody waits: { values: { requests.status: { waiting: open } } }")), "status"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void namesAndValuesMayChangePlaces(String kind) throws Exception {
    given(kind);
    Version swapped = version().migrations("fill: { fill: { requests.note: none } }",
        "swap: { rename: { requests.title: note, requests.note: title }, values: { requests.status: { open: done, done: open } } }");
    Map<String, JsonNode> items = run(swapped);
    assertEquals(List.of("by train", "none", "quiet"), List.copyOf(items.keySet()));
    assertEquals(List.of("Alps", "Sea", "Home"), values(items, "note"));
    assertEquals(List.of("waiting", "done", "open"), values(items, "status"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aLimitThatRowsBreakIsOnlyReported(String kind) throws Exception {
    given(kind);
    Version shorter = version().with("title", "{ type: string, maxLength: 3 }");
    assertEquals(3, run(shorter).size());
    assertTrue(said.contains("/requests: 2 rows in the database") && said.contains("title"), said);
    run(shorter);
    assertEquals("", said, "once is enough");
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aJumpOverAVersionEndsAsTheSteps(String kind) throws Exception {
    String fill = "priority: { fill: { requests.priority: high } }";
    String rename = "urgency: { rename: { requests.priority: urgency }, values: { requests.urgency: { high: now } } }";
    Version second = version().with("priority", "{ type: string }").requires("priority").migrations(fill);
    Version third = version().with("urgency", "{ type: string, enum: [now, later] }").requires("urgency").migrations(fill, rename);
    given(kind);
    run(second);
    assertEquals(List.of("now", "now", "now"), values(run(third), "urgency"));
    String steps = withoutIds(dump());
    if (kind.equals("file")) Files.delete(directory.resolve("data.mv.db"));
    given(kind);
    run(third);
    assertEquals(steps, withoutIds(dump()));
  }

  private static String withoutIds(String dump) {
    return dump.lines().map(line -> line.replaceAll(" id=\\S+", "")).sorted().toList().toString();
  }

  @ParameterizedTest
  @MethodSource("databases")
  void whatHasRunStaysInTheFile(String kind) throws Exception {
    given(kind);
    String fill = "first: { fill: { requests.note: none } }";
    run(version().migrations(fill));
    refused(version().migrations("first: { fill: { requests.note: nothing } }"), "'first' has run", "or other words");
    refused(version().migrations("before: { fill: { requests.days: 1 } }", fill), "'first' has run", "'before'");
    // A version without the entry visits, since the fill leaves its data readable and writable (#100).
    run(version());
    assertTrue(said.contains("does not have the migrations 'first'"), said);
    assertEquals(List.of("by train", "quiet", "none"), values(run(version().migrations(fill, "next: { fill: { requests.days: 1 } }")), "note"));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void nothingChangesUnderARunningApplication(String kind) throws Exception {
    begin(kind);
    try (Server running = start(version())) {
      String message = assertThrows(IllegalArgumentException.class,
          () -> start(version().with("place", "{ type: string }")).close()).getMessage();
      assertTrue(message.contains("still runs. Stop it first"), message);
      if (!kind.equals("file")) start(version()).close(); // the same contract is welcome
      assertEquals(201, new Http(running.uri()).send("POST", "/people", "{\"name\":\"Ada\"}").status());
    }
    run(version().with("place", "{ type: string }"));
  }

  /** Whoever is cut off must not go on with what it knew before. */
  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void nobodyWritesPastAMigration() throws Exception {
    given("PostgreSQL");
    Version next = version().with("status", "{ type: string, enum: [open, done] }")
        .migrations("nobody waits: { values: { requests.status: { waiting: open } } }");
    String waits = "{\"title\":\"Late\",\"status\":\"waiting\"}";
    try (Server old = start(version())) {
      Http http = new Http(old.uri());
      assertEquals(200, http.send("GET", "/requests", "").status());
      cutOff();
      int first = http.send("POST", "/requests", waits).status(); // it may meet a connection that has just ended
      if (first != 201) assertEquals(201, http.send("POST", "/requests", waits).status(), "nothing has changed meanwhile");
      assertThrows(IllegalArgumentException.class, () -> start(next).close(), "it runs again");
      cutOff();
      try (Server now = start(next)) {
        assertEquals(500, http.send("POST", "/requests", waits).status());
        assertEquals(500, http.send("POST", "/requests", waits).status());
        long asked = System.nanoTime();
        assertEquals(500, http.send("POST", "/requests", waits).status());
        assertTrue(System.nanoTime() - asked < TimeUnit.SECONDS.toNanos(5), "it knows already that it has to start again");
        assertEquals(4, items(now, "/requests").size());
      }
    }
  }

  /** Ends every connection of this test, as a restart of the database does. */
  private void cutOff() throws Exception {
    try (Connection connection = DriverManager.getConnection(address); var statement = connection.createStatement()) {
      statement.execute("select pg_terminate_backend(pid) from pg_locks where locktype = 'advisory' and pid <> pg_backend_pid()"
          + " and objid::bigint = hashtext(current_schema())::bigint & 4294967295");
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aQuestionInOnePartKeepsTheOthersAsTheyWere(String kind) throws Exception {
    begin(kind);
    Path one = Files.createDirectories(directory.resolve("one"));
    Path two = Files.createDirectories(directory.resolve("two"));
    Path weave = Files.writeString(directory.resolve("both.yaml"),
        "parts:\n  one: { use: one/weave.yaml, at: /one }\n  two: { use: two/weave.yaml, at: /two }\n");
    version().write(one);
    version().write(two);
    try (Server server = Start.start(weave, 0, address, new InMemoryBroker())) {
      Http http = new Http(server.uri());
      for (String part : List.of("/one", "/two")) {
        assertEquals(201, http.send("POST", part + "/requests", "{\"title\":\"Alps\",\"note\":\"by train\"}").status());
      }
    }
    Version renamed = version().without("note").with("remark", "{ type: string }");
    renamed.write(two);
    version().without("note").with("remark", "{ type: string }").migrations("name: { rename: { requests.note: remark } }").write(one);
    String message = assertThrows(IllegalArgumentException.class, () -> start(weave).close()).getMessage();
    assertTrue(message.contains("in part two: ") && message.contains("requests.note"), message);
    assertFalse(said.contains("has run"), said);
    version().write(one);
    version().write(two);
    try (Server server = Start.start(weave, 0, address, new InMemoryBroker())) {
      assertEquals("by train", items(server, "/one/requests").get("Alps").path("note").asText());
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void nothingIsAValueWhereTheContractSaysSo(String kind) throws Exception {
    begin(kind);
    Version version = version().with("end", "{ type: [string, \"null\"] }").requires("end");
    try (Server server = start(version)) {
      assertEquals(201, new Http(server.uri()).send("POST", "/requests", "{\"title\":\"Alps\",\"end\":null}").status());
    }
    assertEquals(1, run(version.with("place", "{ type: string }")).size());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void theIdOfAnEmptyTableMayTakeAnotherColumn(String kind) throws Exception {
    begin(kind);
    run(version());
    given(version().idIn("request_id"));
    refused(version(), "requests.request_id", "rename");
    assertEquals(3, run(version().idIn("request_id")).size());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void anEmptyColumnFromBeforeIsNewAgain(String kind) throws Exception {
    begin(kind);
    run(version().with("remark", "{ type: string }"));
    given(version());
    refused(version().without("note").with("remark", "{ type: string }"), "requests.note, which holds data", "requests.remark");
  }

  @Test
  void aLinkIsNotReplacedByACopy() throws Exception {
    given("file");
    Files.move(directory.resolve("data.mv.db"), directory.resolve("real.mv.db"));
    Files.createSymbolicLink(directory.resolve("data.mv.db"), directory.resolve("real.mv.db"));
    assertEquals(3, run(version()).size());
    refused(version().with("place", "{ type: string }"), "is a link");
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aTagFromBeforeAMigrationIsTooOld(String kind) throws Exception {
    begin(kind);
    given(version().tagged());
    Version filled = version().tagged().migrations("fill: { fill: { requests.days: 1 } }");
    Map<String, String> tags = tags(version().tagged());
    assertEquals(tags, tags(version().tagged()), "a start alone changes no tag");
    try (Server server = start(filled)) {
      for (var tag : tags.entrySet()) assertEquals(412, put(server, "/requests/" + tag.getKey(), tag.getValue()));
    }
    // While the contract has no tags, nobody keeps them up.
    Map<String, String> old = tags(filled);
    Version untagged = version().migrations("fill: { fill: { requests.days: 1 } }");
    try (Server server = start(untagged)) {
      for (String id : old.keySet()) assertEquals(200, put(server, "/requests/" + id, null));
    }
    try (Server server = start(filled)) {
      for (var tag : old.entrySet()) assertEquals(412, put(server, "/requests/" + tag.getKey(), tag.getValue()));
    }
  }

  private Map<String, String> tags(Version version) throws Exception {
    Map<String, String> tags = new TreeMap<>();
    try (Server server = start(version); HttpClient client = HttpClient.newHttpClient()) {
      for (JsonNode item : items(server, "/requests").values()) {
        URI uri = URI.create(server.uri() + "/requests/" + item.path("id").asText());
        tags.put(item.path("id").asText(), client.send(HttpRequest.newBuilder(uri).build(), BodyHandlers.ofString())
            .headers().firstValue("ETag").orElseThrow());
      }
    }
    return tags;
  }

  private static int put(Server server, String path, String tag) throws Exception {
    HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server.uri() + path))
        .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString("{\"title\":\"New\",\"status\":\"open\"}"));
    if (tag != null) request.header("If-Match", tag);
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request.build(), BodyHandlers.ofString()).statusCode();
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void oneRefusalKeepsEverythingAsItWas(String kind) throws Exception {
    given(kind);
    // The people would get a column and a value, and the requests stand in the way.
    Version half = version().with("status", "{ type: string, enum: [open, done], default: open }")
        .migrations("home: { fill: { people.home: Bern } }");
    half.people.put("home", "{ type: string }");
    refused(half, "status");
  }

  @ParameterizedTest
  @MethodSource("databases")
  void whatAnEndedStartHasLeftIsNotInTheWay(String kind) throws Exception {
    if (!kind.equals("file")) return; // a server takes the changes back itself
    given(kind);
    Files.writeString(directory.resolve("data~next.mv.db"), "half a copy");
    assertEquals(3, run(version().with("place", "{ type: string }")).size());
    assertFalse(Files.exists(directory.resolve("data~next.mv.db")));
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aNewDatabaseHasNothingToCatchUpWith(String kind) throws Exception {
    begin(kind);
    Version third = version().with("urgency", "{ type: string }").migrations("priority: { fill: { requests.priority: high } }",
        "urgency: { rename: { requests.priority: urgency } }", "days: { fill: { requests.days: 1 } }");
    run(third);
    assertEquals("", said);
    given(third);
    assertEquals(List.of("3", "-", "10"), values(run(third), "days"));
  }

  /** The place where it runs has forgotten the sign-in. The version of before must still find its data. */
  @ParameterizedTest
  @MethodSource("databases")
  void aStartWithoutASignInChangesNothing(String kind) throws Exception {
    given(kind);
    String before = dump();
    Path weave = version().without("note").with("remark", "{ type: string }")
        .migrations("name: { rename: { requests.note: remark } }").write(directory);
    Path contract = directory.resolve("openapi.yaml");
    Files.writeString(contract, Files.readString(contract).replace("paths:\n", "security: [ { signIn: [] } ]\npaths:\n")
        .replace("components:\n", "components:\n  securitySchemes: { signIn: { type: http, scheme: bearer } }\n"));
    String message = assertThrows(IllegalArgumentException.class, () -> start(weave).close()).getMessage();
    assertTrue(message.contains("has no sign-in"), message);
    assertEquals(before, dump());
    assertEquals(3, run(version()).size());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void nothingAsADefaultIsNoWord(String kind) throws Exception {
    given(kind);
    Version next = version().with("end", "{ type: [string, \"null\"], default: null }").requires("end")
        .with("rest", "{ type: [integer, \"null\"], default: null }").requires("rest");
    JsonNode item = run(next).get("Alps");
    assertTrue(item.path("end").isMissingNode() || item.path("end").isNull(), item.toString());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void anEmptyPlaceFromBeforeTakesTheData(String kind) throws Exception {
    begin(kind);
    run(version().at("/leaves").with("remark", "{ type: string }"));
    given(version().with("remark", "{ type: string }"));
    run(version());
    Version next = version().at("/leaves").without("note").with("remark", "{ type: string }");
    refused(next, "requests, which holds data", "leaves");
    Map<String, JsonNode> items = run(next.migrations("name: { rename: { requests: leaves, leaves.note: remark } }"));
    assertEquals("by train", items.get("Alps").path("remark").asText());
  }

  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void theOrderOfThePartsIsNoTrap() throws Exception {
    begin("PostgreSQL");
    version().write(Files.createDirectories(directory.resolve("one")));
    version().write(Files.createDirectories(directory.resolve("two")));
    String one = "  one: { use: one/weave.yaml, at: /one }\n";
    String two = "  two: { use: two/weave.yaml, at: /two }\n";
    Path weave = Files.writeString(directory.resolve("both.yaml"), "parts:\n" + one + two);
    Path other = Files.writeString(directory.resolve("other.yaml"), "parts:\n" + two + one);
    try (var starts = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 5; round++) {
        List<Future<Boolean>> both = new ArrayList<>();
        for (Path file : List.of(weave, other)) {
          both.add(starts.submit(() -> {
            Start.start(file, 0, address, new InMemoryBroker()).close();
            return true;
          }));
        }
        for (Future<Boolean> started : both) assertTrue(started.get(30, TimeUnit.SECONDS));
      }
    }
  }

  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void nobodyWaitsForeverForAnotherStart() {
    begin("PostgreSQL");
    PGSimpleDataSource database = new PGSimpleDataSource();
    database.setUrl(address);
    try (OwnTables first = new OwnTables(database, text -> {}); OwnTables second = new OwnTables(database, text -> {}, Duration.ofMillis(200))) {
      assertEquals(List.of(), first.prepare(null, List.of()));
      List<String> problems = second.prepare(null, List.of());
      assertTrue(problems.size() == 1 && problems.getFirst().contains("Another start still works"), problems.toString());
      first.commit();
      first.close();
      assertEquals(List.of(), second.prepare(null, List.of()));
    }
  }

  /** The copy of a changed file must not take the name of another one, whatever a part is called. */
  @ParameterizedTest
  @MethodSource("databases")
  void aPartMayHaveAnyName(String kind) throws Exception {
    begin(kind);
    for (String part : List.of("one", "inner")) version().write(Files.createDirectories(directory.resolve(part)));
    Path alone = Files.copy(directory.resolve("one/weave.yaml"), directory.resolve("one/alone.yaml"));
    Path weave = Files.writeString(directory.resolve("both.yaml"), "parts:\n  one: { use: one/alone.yaml, at: /one }\n");
    start(weave).close();
    Files.writeString(alone, "parts:\n  next: { use: ../inner/weave.yaml, at: /next }\n", StandardOpenOption.APPEND);
    try (Server server = start(weave)) {
      assertEquals(201, new Http(server.uri()).send("POST", "/one/next/requests", "{\"title\":\"Alps\"}").status());
    }
    // In this process the database would stay open without its file.
    if (kind.equals("file")) assertTrue(Files.exists(directory.resolve("data-one.next.mv.db")));
    try (Server server = start(weave)) {
      assertEquals(Set.of("Alps"), items(server, "/one/next/requests").keySet());
    }
  }

  /** Nobody who has seen the item without the note may write over it. */
  @ParameterizedTest
  @MethodSource("databases")
  void aTagFromBeforeAColumnCameBackIsTooOld(String kind) throws Exception {
    begin(kind);
    given(version().tagged());
    Map<String, String> tags = tags(version().tagged().without("note"));
    try (Server server = start(version().tagged().migrations("back: { keep: [requests.note] }"))) {
      for (var tag : tags.entrySet()) assertEquals(412, put(server, "/requests/" + tag.getKey(), tag.getValue()));
      assertEquals("by train", items(server, "/requests").get("Alps").path("note").asText());
    }
  }

  /** The version between has made the column wider, and this database has never seen it. */
  @ParameterizedTest
  @MethodSource("databases")
  void aJumpFillsAWholeNumberWithANumber(String kind) throws Exception {
    given(kind);
    Version third = version().with("days", "{ type: number }").migrations("days: { fill: { requests.days: 2.5 } }");
    assertEquals(List.of("3", "2.5", "10"), values(run(third), "days"));
  }

  /** The version between has given the empty column up, and this database has never seen it. */
  @ParameterizedTest
  @MethodSource("databases")
  void aJumpRenamesOntoAnEmptyColumn(String kind) throws Exception {
    begin(kind);
    given(version().with("remark", "{ type: string }"));
    Version later = version().without("note").with("remark", "{ type: string }")
        .migrations("name: { rename: { requests.note: remark } }");
    assertEquals("by train", run(later).get("Alps").path("remark").asText());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aJumpRenamesOntoAnEmptyTable(String kind) throws Exception {
    begin(kind);
    try (Server server = start(version())) {
      assertEquals(201, new Http(server.uri()).send("POST", "/requests", "{\"title\":\"Alps\"}").status());
    }
    Version later = version().withoutPeople().at("/people").migrations("name: { rename: { requests: people } }");
    assertEquals(1, run(later).size());
  }

  @ParameterizedTest
  @MethodSource("databases")
  void anEmptyColumnFromBeforeCanBeFilled(String kind) throws Exception {
    begin(kind);
    given(version().with("priority", "{ type: string }"));
    run(version());
    Version next = version().with("priority", "{ type: integer }").requires("priority")
        .migrations("priority: { fill: { requests.priority: 5 } }");
    assertEquals(List.of("5", "5", "5"), values(run(next), "priority"));
  }

  /** Nothing is a value here, so a row without one stands in nobody's way. */
  @ParameterizedTest
  @MethodSource("databases")
  void whatMayBeNothingCanBeDropped(String kind) throws Exception {
    given(kind);
    run(version().without("note"));
    Version next = version().with("note", "{ type: [string, \"null\"] }").requires("note").migrations("note: { drop: [requests.note] }");
    assertEquals(List.of("-", "-", "-"), values(run(next), "note"));
  }

  /** The word list has no null, so nothing is still missing there. */
  @Test
  void aWordListDecidesWhetherNothingIsAWord() throws Exception {
    Version next = version().with("status", "{ type: [string, \"null\"], enum: [open, done] }").requires("status")
        .migrations("status: { drop: [requests.status] }");
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(next.write(directory),
        Start.registry("words", new InMemoryBroker()))).getMessage();
    assertTrue(message.contains("the contract requires it"), message);
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aTableThatComesBackIsOneQuestion(String kind) throws Exception {
    begin(kind);
    Version first = version();
    first.people.put("home", "{ type: string }");
    given(first);
    run(version().withoutPeople());
    Version next = version().migrations("home: { fill: { people.home: Bern } }");
    next.people.put("home", "{ type: string }");
    refused(next, "drop: [people]", "keep: [people]");
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aTagStaysTooOldWhenTablesChangePlaces(String kind) throws Exception {
    begin(kind);
    given(version().tagged());
    Map<String, String> tags = tags(version().tagged());
    Version next = version().tagged().at("/leaves").migrations("fill: { fill: { requests.days: 1 } }",
        "swap: { rename: { requests: people, people: requests } }", "name: { rename: { people: leaves, requests: people } }");
    try (Server server = start(next)) {
      for (var tag : tags.entrySet()) assertEquals(412, put(server, "/leaves/" + tag.getKey(), tag.getValue()));
    }
  }

  /** A program that reads all day, such as a backup, holds a lock on the table. */
  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void nobodyWaitsForeverForAReader() throws Exception {
    given("PostgreSQL");
    Version next = version().with("place", "{ type: string }");
    Path weave = next.write(directory);
    var resources = Weaver.application(weave, Start.registry("reader", new InMemoryBroker())).resources().values().stream()
        .map(Weaver.Woven::resource).toList();
    PGSimpleDataSource database = new PGSimpleDataSource();
    database.setUrl(address);
    try (Connection reader = DriverManager.getConnection(address); var statement = reader.createStatement();
        OwnTables tables = new OwnTables(database, text -> {}, Duration.ofMillis(200))) {
      reader.setAutoCommit(false);
      statement.executeQuery("select * from requests").close();
      List<String> problems = tables.prepare(null, resources);
      assertTrue(problems.size() == 1 && problems.getFirst().contains("reads or writes the tables"), problems.toString());
    }
    assertEquals(3, run(next).size());
  }
}
