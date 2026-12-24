package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** An item may hold lists and objects. They are kept with it as they are, and a mistake inside has a place. */
class NestedTest {
  /** Here a price counts to its last digit. */
  private static final ObjectMapper EXACT = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Baskets, version: 1.0.0 }
      paths:
        /baskets:
          post:
            requestBody: { $ref: "#/components/requestBodies/Basket" }
            responses: { "201": { $ref: "#/components/responses/Basket" } }
        /baskets/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get:
            responses:
              "200":
                description: OK
                headers: { ETag: { schema: { type: string } } }
                content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } }
          put:
            parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
            requestBody: { $ref: "#/components/requestBodies/Basket" }
            responses: { "200": { $ref: "#/components/responses/Basket" } }
        /baskets/{id}/close:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          post:
            parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
            responses: { "200": { $ref: "#/components/responses/Basket" } }
      components:
        parameters:
          ifMatch: { name: If-Match, in: header, required: true, schema: { type: string } }
        schemas:
          Basket:
            type: object
            required: [id, currency, lines, status]
            properties:
              id: { type: string, readOnly: true }
              currency: { type: string, enum: [CHF, EUR] }
              lines: { type: array, minItems: 1, items: { $ref: "#/components/schemas/Line" } }
              gifts: { type: array, items: { $ref: "#/components/schemas/Line" } }
              address: { type: object, properties: { street: { type: string }, number: { type: integer } } }
              status: { type: string, readOnly: true, enum: [open, closed], default: open }
          Line:
            type: object
            required: [sku, quantity, unitPrice]
            additionalProperties: false
            properties:
              sku: { type: string, minLength: 1 }
              quantity: { type: integer, minimum: 1 }
              unitPrice: { type: number, minimum: 0 }
              parts: { type: array, items: { $ref: "#/components/schemas/Line" } }
        requestBodies:
          Basket: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } }
        responses:
          Basket: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } }
      """;
  private static final String PEN = "{\"sku\":\"PEN\",\"quantity\":1,\"unitPrice\":2}";

  @TempDir Path directory;

  static Stream<String> databases() {
    return LastingTest.databases();
  }

  private String address(String kind) {
    return kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
  }

  private Server start(String address) throws Exception {
    return Start.start(weave(CONTRACT, ""), 0, address, new InMemoryBroker());
  }

  private Path weave(String contract, String more) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    return Files.writeString(directory.resolve("weave.yaml"), """
        openapi: openapi.yaml
        resources:
          /baskets:
            state: status
            actions: { close: { from: open, to: closed } }
        """ + more);
  }

  private static String basket(String... lines) {
    return "{\"currency\":\"CHF\",\"lines\":[" + String.join(",", lines) + "]}";
  }

  /** The answer with every digit, which the client of the other tests does not keep. */
  private static JsonNode exact(Server server, String method, String path, String body) throws Exception {
    URI at = URI.create("http://localhost:" + server.uri().getPort() + path);
    var request = HttpRequest.newBuilder(at).header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
    try (HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build()) {
      return EXACT.readTree(client.send(request.build(), BodyHandlers.ofString()).body());
    }
  }

  @Test
  void aRefusalNamesThePlace() throws Exception {
    Map<String, String> wrong = new LinkedHashMap<>();
    wrong.put("{\"currency\":\"CHF\"}", "/lines");
    wrong.put(basket(), "/lines");
    wrong.put("{\"currency\":\"CHF\",\"lines\":\"PEN\"}", "/lines");
    wrong.put(basket(PEN, "3"), "/lines/1");
    wrong.put(basket(PEN, "{\"quantity\":1,\"unitPrice\":2}"), "/lines/1/sku");
    wrong.put(basket(PEN.replace("PEN", "")), "/lines/0/sku");
    wrong.put(basket(PEN, PEN.replace(":1", ":0")), "/lines/1/quantity");
    wrong.put(basket(PEN.replace(":1", ":1.5")), "/lines/0/quantity");
    wrong.put(basket(PEN.replace(":1", ":9223372036854775808")), "/lines/0/quantity");
    wrong.put(basket(PEN, PEN, PEN.replace(":2", ":-0.01")), "/lines/2/unitPrice");
    wrong.put(basket(PEN.replace("{", "{\"colour\":\"red\",")), "/lines/0/colour");
    wrong.put(basket(PEN.replace(":1", ":0"), PEN, PEN.replace("PEN", "")), "/lines/0/quantity /lines/2/sku");
    wrong.put(basket(PEN.replace(":2", ":1e1001")), "/lines/0/unitPrice");
    wrong.put(basket(PEN).replace("CHF", "USD"), "/currency");
    wrong.put(basket(PEN.replace("}", ",\"parts\":[" + PEN + "," + PEN.replace(":1", ":1e30") + "]}")), "/lines/0/parts/1/quantity");
    wrong.put(basket(PEN).replace("{\"currency\"", "{\"address\":{\"number\":\"5a\"},\"currency\""), "/address/number");
    try (Server server = start("jdbc:h2:mem:" + directory.getFileName())) {
      Http http = new Http(server.uri());
      for (var one : wrong.entrySet()) {
        Http.Answer answer = http.send("POST", "/baskets", one.getKey());
        assertEquals(400, answer.status(), one.getKey());
        List<String> places = new ArrayList<>();
        answer.body().path("errors").forEach(error -> {
          places.add(error.path("at").asText());
          assertEquals(error.path("at").asText().split("/")[1], error.path("property").asText(), "the property of the item");
        });
        assertEquals(one.getValue(), String.join(" ", places), one.getKey());
      }
      Http.Answer whole = http.send("POST", "/baskets", basket(PEN.replace(":1", ":2.0")));
      assertEquals("2", whole.body().at("/lines/0/quantity").toString());
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void aListComesBackAsItWasAfterARestart(String kind) throws Exception {
    String address = address(kind);
    Random random = new Random(6);
    Map<String, JsonNode> sent = new LinkedHashMap<>();
    try (Server server = start(address)) {
      for (int i = 0; i < 300; i++) {
        ObjectNode basket = EXACT.createObjectNode().put("currency", "CHF");
        basket.set("lines", lines(random));
        if (i % 3 == 0) basket.putArray("gifts"); // nothing is something else than no gifts
        if (i % 5 == 0) basket.putObject("address").put("street", "Rue de l'\"Été\"").put("number", 5);
        JsonNode made = exact(server, "POST", "/baskets", plain(basket));
        same(basket, made);
        sent.put(made.path("id").asText(), basket);
      }
    }
    try (Server server = start(address)) {
      for (var one : sent.entrySet()) same(one.getValue(), exact(server, "GET", "/baskets/" + one.getKey(), ""));
    }
  }

  private static String plain(JsonNode node) throws Exception {
    return EXACT.writeValueAsString(node);
  }

  private static ArrayNode lines(Random random) {
    List<String> words = List.of("FIBER-CORE", "Grüße", "a \"quote\"", "two\nlines", "😀", "日本", "back\\slash", "'", " ");
    ArrayNode lines = EXACT.createArrayNode();
    for (int i = 0, many = 1 + random.nextInt(20); i < many; i++) {
      BigDecimal price = switch (i % 4) {
        case 0 -> new BigDecimal("1.10");
        case 1 -> new BigDecimal("3500.0");
        default -> new BigDecimal(new BigInteger(1 + random.nextInt(99), random), random.nextInt(21));
      };
      lines.addObject().put("sku", words.get(random.nextInt(words.size())) + i).put("quantity", 1 + random.nextInt(1000)).put("unitPrice", price);
    }
    return lines;
  }

  private static void same(JsonNode expected, JsonNode found) {
    for (String name : List.of("currency", "lines", "gifts", "address")) {
      assertEquals(expected.has(name), found.has(name), name);
      if (expected.has(name)) assertTrue(Scenarios.same(expected.get(name), found.get(name)), () -> expected.get(name) + "\n" + found.get(name));
    }
  }

  @ParameterizedTest
  @MethodSource("databases")
  void onlyOneOfTwoWins(String kind) throws Exception {
    try (Server server = start(address(kind)); var pool = Executors.newFixedThreadPool(2)) {
      Http http = new Http(server.uri());
      for (int i = 0; i < 100; i++) {
        String path = "/baskets/" + http.send("POST", "/baskets", basket(PEN.replace(":2", ":1.10"))).body().path("id").asText();
        String tag = http.send("GET", path, "").headers().firstValue("ETag").orElseThrow();
        Callable<Http.Answer> close = () -> http.send("POST", path + "/close", "", "If-Match", tag);
        Callable<Http.Answer> change = () -> http.send("PUT", path, basket(PEN, PEN), "If-Match", tag);
        List<Integer> answers = new ArrayList<>();
        for (var answer : pool.invokeAll(List.of(close, i % 2 == 0 ? close : change))) answers.add(answer.get().status());
        assertEquals(1, answers.stream().filter(status -> status == 200).count(), () -> "" + answers);
        assertTrue(answers.stream().allMatch(status -> List.of(200, 409, 412).contains(status)), () -> "" + answers);
      }
    }
  }

  @Test
  void whatNobodyWouldKeepOutIsRefused() throws Exception {
    Path weave = weave(CONTRACT.replace("sku: { type: string,", "sku: { readOnly: true, type: string,"), "");
    String message = assertThrows(IllegalArgumentException.class, () -> Start.start(weave, 0, "jdbc:h2:mem:never", new InMemoryBroker())).getMessage();
    assertTrue(message.contains("'lines[].sku' must not be readOnly inside a list or an object"), message);
  }

  @Test
  void itIsRefusedInEveryFormOfAContract() throws Exception {
    for (String entry : List.of(
        "{ properties: { sku: { $ref: \"#/components/schemas/Text\", readOnly: true } } }",
        "{ allOf: [ { properties: { sku: { readOnly: true } } } ] }",
        "{ if: { properties: { sku: { const: PEN } } }, then: { properties: { size: { readOnly: true } } } }",
        "{ additionalProperties: { writeOnly: true } }")) {
      Path weave = weave(CONTRACT.replace("items: { $ref: \"#/components/schemas/Line\" }", "items: " + entry)
          .replace("  schemas:\n", "  schemas:\n    Text: { type: string }\n"), "");
      String message = assertThrows(IllegalArgumentException.class, () -> Start.start(weave, 0, "jdbc:h2:mem:never", new InMemoryBroker()), entry).getMessage();
      assertTrue(message.contains("inside a list or an object"), message);
    }
  }
}
