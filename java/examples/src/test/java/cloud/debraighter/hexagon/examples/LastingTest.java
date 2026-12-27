package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.lending.Lending;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** What an application keeps is there after its end, and means the same in a file and on PostgreSQL. */
class LastingTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Things, version: 1.0.0 }
      paths:
        /things:
          get:
            parameters:
              - { name: q, in: query, schema: { type: string } }
              - { name: sort, in: query, schema: { type: string, enum: [name, -name, size, -size, note, -note] } }
              - { name: limit, in: query, schema: { type: integer, minimum: 1, maximum: 100 } }
              - { name: offset, in: query, schema: { type: integer, minimum: 0 } }
            responses: { "200": { $ref: "#/components/responses/Things" } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Thing" } } } }
            responses: { "201": { $ref: "#/components/responses/Thing" } }
        /things/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { $ref: "#/components/responses/Thing" } } }
      components:
        schemas:
          Thing:
            type: object
            required: [id, name]
            properties:
              id: { type: string, readOnly: true }
              name: { type: string }
              size: { type: integer }
              price: { type: number }
              note: { type: string }
        responses:
          Thing: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Thing" } } } }
          Things:
            description: OK
            content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Thing" } } } }
      """;

  @TempDir Path directory;

  /** The kinds of a database, by name. */
  static Stream<String> databases() {
    return System.getenv(Postgres.ADDRESS) == null ? Stream.of("file") : Stream.of("file", "PostgreSQL");
  }

  private String address(String kind) {
    return kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
  }

  private Server start(String contract, String address) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nresources: { /things: {} }\n");
    return Start.start(weave, 0, address, new InMemoryBroker());
  }

  private static JsonNode create(Http http, Object thing) throws Exception {
    Http.Answer answer = http.send("POST", "/things", JSON.valueToTree(thing).toString());
    assertEquals(201, answer.status(), () -> "" + answer.body());
    return answer.body();
  }

  private static List<String> names(Http http, String query) throws Exception {
    return StreamSupport.stream(http.send("GET", "/things?" + query, "").body().spliterator(), false)
        .map(thing -> thing.path("name").asText()).toList();
  }

  @ParameterizedTest
  @MethodSource("databases")
  void whatWasSentComesBackAfterARestart(String kind) throws Exception {
    String address = address(kind);
    ObjectNode sent = JSON.createObjectNode().put("name", "A \"quote\", an 'apostrophe',\na line and 😀")
        .put("size", 123456789012345678L).put("price", new BigDecimal("12.50")).put("note", "");
    String id;
    try (Server server = start(CONTRACT, address)) {
      id = create(new Http(server.uri()), sent).path("id").asText();
    }
    try (Server server = start(CONTRACT, address)) {
      ObjectNode found = (ObjectNode) new Http(server.uri()).send("GET", "/things/" + id, "").body();
      assertEquals(0, new BigDecimal("12.50").compareTo(found.path("price").decimalValue()));
      found.remove(List.of("id", "price"));
      sent.remove("price");
      assertEquals(Http.normalize(sent), found);
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void listsHaveTheSameOrderEverywhere(String kind) throws Exception {
    try (Server server = start(CONTRACT, address(kind))) {
      Http http = new Http(server.uri());
      create(http, Map.of("name", "apfel", "size", 2));
      create(http, Map.of("name", "Zebra"));
      create(http, Map.of("name", "Äpfel", "size", 10, "note", "MÜLLER"));
      assertEquals(List.of("Zebra", "apfel", "Äpfel"), names(http, "sort=name"));
      assertEquals(List.of("Äpfel", "apfel", "Zebra"), names(http, "sort=-name"));
      assertEquals(List.of("Zebra", "apfel", "Äpfel"), names(http, "sort=size"), "nothing comes first");
      assertEquals(List.of("Äpfel", "apfel", "Zebra"), names(http, "sort=-size"), "nothing comes last");
      assertEquals(List.of("Äpfel"), names(http, "sort=note&limit=1&offset=2"));
      assertEquals(List.of("Äpfel"), names(http, "sort=-note&limit=1"));
      assertEquals(List.of("Äpfel"), names(http, "q=m%C3%BCller"));
      assertEquals(List.of("Äpfel"), names(http, "q=%C3%84PF"));
    }
  }

  /** Both parts have a table of their own, although neither knows of the other. */
  @ParameterizedTest
  @MethodSource("databases")
  void everyPartKeepsItsOwnData(String kind) throws Exception {
    String address = address(kind);
    Path lending = Path.of("../../example/lending/weave.yaml");
    String loan;
    try (Server server = Lending.start(0, lending, address, new InMemoryBroker())) {
      Http http = new Http(server.uri());
      String book = http.send("POST", "/library/books", "{\"title\":\"Dune\",\"year\":1965}").body().path("id").asText();
      String member = http.send("POST", "/library/members", "{\"name\":\"Ada\"}").body().path("id").asText();
      Http.Answer lent = http.send("POST", "/library/loans",
          JSON.createObjectNode().put("bookId", book).put("memberId", member).put("days", 14).toString());
      assertEquals(201, lent.status(), () -> "" + lent.body());
      loan = lent.body().path("id").asText();
      assertEquals(200, http.send("POST", "/library/loans/" + loan + "/approve", "").status());
    }
    try (Server server = Lending.start(0, lending, address, new InMemoryBroker())) {
      Http http = new Http(server.uri());
      assertEquals("active", http.send("GET", "/library/loans/" + loan, "").body().path("status").asText());
      assertEquals(1, http.send("GET", "/desk/pickups", "").body().size());
    }
    if (kind.equals("file")) assertTrue(Files.exists(directory.resolve("data-desk.mv.db")));
  }

  /** Otherwise the parts of every application with a mistake here would meet in one schema. */
  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void aSchemaThatIsNotThereIsNoPlaceForParts() {
    String address = Postgres.schema() + "_missing";
    String message = assertThrows(IllegalArgumentException.class,
        () -> Lending.start(0, Path.of("../../example/lending/weave.yaml"), address, new InMemoryBroker())).getMessage();
    assertTrue(message.contains("is not there"), message);
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aTableOfSomebodyElseIsRefused(String kind) throws Exception {
    String address = address(kind);
    try (var connection = DriverManager.getConnection(address); var statement = connection.createStatement()) {
      statement.execute("create table \"things\" (\"id\" varchar primary key)");
    }
    String message = assertThrows(IllegalArgumentException.class, () -> start(CONTRACT, address)).getMessage();
    assertTrue(message.contains("The table 'things' is there already"), message);
  }

  /** Several instances may begin on the same empty database. */
  @ParameterizedTest
  @MethodSource("databases")
  void instancesMayStartTogether(String kind) throws Exception {
    if (kind.equals("file")) return; // a file belongs to one process
    String address = address(kind);
    start(CONTRACT, Postgres.schema()).close(); // writes the files, which all of them read
    Path weave = directory.resolve("weave.yaml");
    List<Exception> failures = new ArrayList<>();
    List<Thread> starts = Stream.generate(() -> Thread.ofVirtual().unstarted(() -> {
      try {
        Start.start(weave, 0, address, new InMemoryBroker()).close();
      } catch (Exception e) {
        synchronized (failures) {
          failures.add(e);
        }
      }
    })).limit(5).toList();
    starts.forEach(Thread::start);
    for (Thread start : starts) start.join();
    assertEquals(List.of(), failures);
  }

  /** A weave file may choose with set that the data of one part may be lost, whatever the others keep. */
  @ParameterizedTest
  @MethodSource("databases")
  void aPartInMemoryIsLostBesideTheOthers(String kind) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), CONTRACT);
    Files.writeString(directory.resolve("things.yaml"), "openapi: openapi.yaml\nresources: { /things: {} }\n");
    Path weave = Files.writeString(directory.resolve("weave.yaml"), """
        parts:
          kept: { use: things.yaml, at: /kept }
          lost: { use: things.yaml, at: /lost }
        set: { lost.store: database in memory }
        """);
    String address = address(kind);
    try (Server first = Start.start(weave, 0, address, new InMemoryBroker())) {
      for (String part : List.of("kept", "lost")) {
        assertEquals(201, new Http(first.uri()).send("POST", "/" + part + "/things", "{\"name\":\"shovel\"}").status());
      }
    }
    try (Server second = Start.start(weave, 0, address, new InMemoryBroker())) {
      assertEquals(1, new Http(second.uri()).send("GET", "/kept/things", "").body().size());
      assertEquals(0, new Http(second.uri()).send("GET", "/lost/things", "").body().size());
    }
  }
}
