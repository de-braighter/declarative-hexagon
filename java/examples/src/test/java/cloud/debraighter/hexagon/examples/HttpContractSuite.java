package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;

/**
 * The part of the test skeleton that speaks HTTP only: written once, run for every resource and action. It knows
 * nothing but the declarations and talks to the application over HTTP. An item that only a message brings in comes
 * through the broker. {@link ContractSuite} adds the events, so a build that has no broker yet can be judged here.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class HttpContractSuite {
  private static final YAMLMapper YAML = new YAMLMapper();
  /** One code point beyond the Basic Multilingual Plane, two UTF-16 units. */
  private static final String EMOJI = "\uD83D\uDE00";

  final InMemoryBroker broker = new InMemoryBroker();
  Http http;

  /** The weave file. It names the OpenAPI contract. */
  abstract Path weave();

  /** Starts the application under test and returns its address. */
  abstract URI start(InMemoryBroker broker) throws Exception;

  abstract void stop();

  /** The database with this name, in memory unless a test says otherwise. */
  String database(String name) {
    return name;
  }

  @BeforeAll
  void startApplication() throws Exception {
    http = new Http(start(broker));
  }

  @AfterAll
  void stopApplication() {
    stop();
  }

  JsonNode openapi() throws Exception {
    return Declarations.contract(weave().resolveSibling(YAML.readTree(weave().toFile()).path("openapi").asText()));
  }

  /** The item schema of a collection, as the list operation of the contract names it. */
  static JsonNode schemaOf(JsonNode document, String path) {
    String name = document.path("paths").path(path).at("/get/responses/200/$ref").asText();
    String schema = document.at(name.substring(1) + "/content/application~1json/schema/items/$ref").asText();
    return document.at(schema.substring(1));
  }

  @TestFactory
  Stream<DynamicContainer> everyResourceKeepsTheContract() throws Exception {
    JsonNode document = openapi();
    JsonNode paths = document.path("paths");
    return paths.properties().stream()
        .filter(path -> !path.getKey().contains("{"))
        .map(path -> DynamicContainer.dynamicContainer(path.getKey(),
            tests(document, path.getKey(), path.getValue(), paths.path(path.getKey() + "/{id}"),
                schemaOf(document, path.getKey()))));
  }

  @TestFactory
  Stream<DynamicContainer> everyActionKeepsItsTransitions() throws Exception {
    JsonNode document = openapi();
    return YAML.readTree(weave().toFile()).path("resources").properties().stream()
        .filter(resource -> resource.getValue().has("actions"))
        .map(resource -> {
          String path = resource.getKey();
          Machine machine = new Machine(document, path, resource.getValue());
          var tests = new ArrayList<DynamicTest>();
          machine.transitions.forEach((action, transition) -> {
            add(tests, "'" + action + "' on an unknown id is not found", () ->
                assertEquals(404, machine.act("unknown", action).status()));
            machine.routes.forEach((state, route) -> {
              if (transition.from().contains(state)) {
                add(tests, "'" + action + "' leads from " + state + " to " + transition.to(), () -> {
                  String id = machine.itemIn(state);
                  Http.Answer answer = machine.act(id, action);
                  assertEquals(200, answer.status(), () -> "" + answer.body());
                  assertEquals(transition.to(), answer.body().path(machine.state).asText());
                  assertEquals(answer.body(), http.send("GET", path + "/" + id, "").body());
                });
              } else {
                add(tests, "'" + action + "' is rejected in state " + state, () -> {
                  String id = machine.itemIn(state);
                  assertEquals(409, machine.act(id, action).status());
                  assertEquals(state, http.send("GET", path + "/" + id, "").body().path(machine.state).asText());
                });
              }
            });
          });
          return DynamicContainer.dynamicContainer(path, tests);
        });
  }

  /** A hook for a test of an application whose messages have another form than its items. */
  ObjectNode messageFor(String channel, ObjectNode item) {
    return item;
  }

  record Transition(List<String> from, String to) {}

  /** The states and actions of one resource, and how to bring a new item into each state. */
  final class Machine {
    final JsonNode document;
    final String path;
    final String state;
    final JsonNode example;
    final JsonNode schema;
    final JsonNode second;
    final String creating;
    final Map<String, Transition> transitions = new LinkedHashMap<>();
    /** The actions that lead from a new item to a state, for every state that can be reached. */
    final Map<String, List<String>> routes = new LinkedHashMap<>();

    Machine(JsonNode document, String path, JsonNode special) {
      this.document = document;
      this.path = path;
      this.schema = schemaOf(document, path);
      this.second = schema.path("examples").path(1);
      // Without a POST in the contract, items come into being through a message.
      this.creating = document.path("paths").path(path).has("post") ? null : special.path("receive").properties().stream()
          .filter(on -> on.getValue().asText().equals("create")).map(Map.Entry::getKey).findFirst().orElseThrow();
      this.state = special.path("state").asText();
      this.example = schema.path("examples").path(0);
      special.path("actions").properties().forEach(action -> {
        List<String> from = new ArrayList<>();
        JsonNode declared = action.getValue().path("from");
        if (declared.isArray()) declared.forEach(name -> from.add(name.asText())); else from.add(declared.asText());
        transitions.put(action.getKey(), new Transition(from, action.getValue().path("to").asText()));
      });
      routes.put(schema.path("properties").path(state).path("default").asText(), List.of());
      List<String> open = new ArrayList<>(routes.keySet());
      while (!open.isEmpty()) {
        String current = open.removeFirst();
        transitions.forEach((action, transition) -> {
          if (transition.from().contains(current) && !routes.containsKey(transition.to())) {
            List<String> route = new ArrayList<>(routes.get(current));
            route.add(action);
            routes.put(transition.to(), route);
            open.add(transition.to());
          }
        });
      }
    }

    /** Sends a message that is a new item: the example, an id, and the defaults for whatever else the item requires. */
    ObjectNode announce(String channel) {
      ObjectNode message = example.deepCopy();
      message.put("id", UUID.randomUUID().toString());
      schema.path("required").forEach(name -> {
        if (!message.has(name.asText())) message.set(name.asText(), schema.path("properties").path(name.asText()).path("default"));
      });
      broker.publish(channel, messageFor(channel, message));
      return message;
    }

    /** Calls an action with the example of its input, if the contract has one. */
    Http.Answer act(String id, String action) throws Exception {
      JsonNode body = resolved(document.path("paths").path(path + "/{id}/" + action).at("/post/requestBody"));
      JsonNode input = resolved(body.at("/content/application~1json/schema")).path("examples").path(0);
      String call = path + "/" + id + "/" + action;
      return input.isMissingNode() ? http.send("POST", call, "") : http.send("POST", call, input);
    }

    private JsonNode resolved(JsonNode node) {
      return node.has("$ref") ? document.at(node.path("$ref").asText().substring(1)) : node;
    }

    /** Creates an item and brings it into the state. Returns its id. */
    String itemIn(String target) throws Exception {
      String id = creating == null
          ? create(path, example).path("id").asText() : announce(creating).path("id").asText();
      for (String action : routes.get(target)) {
        assertEquals(200, act(id, action).status());
      }
      return id;
    }
  }

  private List<DynamicTest> tests(
      JsonNode document, String path, JsonNode collection, JsonNode item, JsonNode schema) {
    var tests = new ArrayList<DynamicTest>();
    JsonNode first = schema.path("examples").path(0);
    JsonNode second = schema.path("examples").path(1);

    add(tests, "an unknown id is not found", () ->
        assertEquals(404, http.send("GET", path + "/unknown", "").status()));

    if (collection.has("post")) {
      add(tests, "what was created can be read and listed", () -> {
        ObjectNode created = create(path, first);
        assertEquals(created, http.send("GET", path + "/" + created.path("id").asText(), "").body());
        assertTrue(ids(path).contains(created.path("id").asText()));
      });
      add(tests, "the id is not up to the client", () -> {
        ObjectNode withId = first.deepCopy();
        withId.put("id", "mine");
        Http.Answer answer = http.send("POST", path, withId);
        assertEquals(201, answer.status());
        assertFalse(answer.body().path("id").asText().equals("mine"));
      });
      add(tests, "an unknown field is rejected", () -> {
        ObjectNode extended = first.deepCopy();
        extended.put("unknownField", 1);
        assertEquals(400, http.send("POST", path, extended).status());
      });
      schema.path("properties").properties().forEach(property ->
          addLengthTests(tests, path, first, property.getKey(), property.getValue()));
      for (JsonNode required : schema.path("required")) {
        if (schema.path("properties").path(required.asText()).path("readOnly").asBoolean()) continue;
        add(tests, "'" + required.asText() + "' is required", () -> {
          ObjectNode incomplete = first.deepCopy();
          incomplete.remove(required.asText());
          assertEquals(400, http.send("POST", path, incomplete).status());
        });
      }
    }
    Map<String, JsonNode> parameters = new LinkedHashMap<>();
    collection.path("get").path("parameters").forEach(reference -> {
      JsonNode parameter = reference.has("$ref")
          ? document.at(reference.path("$ref").asText().substring(1)) : reference;
      parameters.put(parameter.path("name").asText(), parameter.path("schema"));
    });
    add(tests, "an unknown query parameter is rejected", () ->
        assertEquals(400, http.send("GET", path + "?unknownParameter=1", "").status()));
    parameters.keySet().stream().filter(schema.path("properties")::has).filter(name -> collection.has("post")).forEach(name ->
        add(tests, "'" + name + "' filters", () -> {
          ObjectNode match = create(path, first);
          ObjectNode other = create(path, second);
          JsonNode found = search(path, parameters, name + "=" + encode(match.path(name).asText()));
          found.forEach(hit -> assertEquals(match.path(name), hit.path(name)));
          assertTrue(found.findValuesAsText("id").contains(match.path("id").asText()));
          assertEquals(match.path(name).equals(other.path(name)),
              found.findValuesAsText("id").contains(other.path("id").asText()));
        }));
    if (parameters.containsKey("q")) {
      add(tests, "'q' finds text, ignoring case", () -> {
        String text = first.properties().stream().map(Map.Entry::getValue)
            .filter(JsonNode::isTextual).findFirst().orElseThrow().asText();
        String match = create(path, first).path("id").asText();
        String other = create(path, second).path("id").asText();
        var found = search(path, parameters, "q=" + encode(text.substring(1).toUpperCase())).findValuesAsText("id");
        assertTrue(found.contains(match));
        assertFalse(found.contains(other));
        assertEquals(0, search(path, parameters, "q=" + encode("%")).size());
      });
    }
    for (JsonNode value : parameters.getOrDefault("sort", MissingNode.getInstance()).path("enum")) {
      add(tests, "'sort=" + value.asText() + "' sorts", () -> {
        create(path, second);
        create(path, first);
        create(path, second);
        boolean descending = value.asText().startsWith("-");
        String property = descending ? value.asText().substring(1) : value.asText();
        JsonNode found = search(path, parameters, "sort=" + value.asText());
        assertTrue(found.size() >= 3);
        for (int i = 1; i < found.size(); i++) {
          int order = compare(found.path(i - 1).path(property), found.path(i).path(property));
          assertTrue(descending ? order >= 0 : order <= 0, found::toString);
        }
      });
    }
    if (parameters.containsKey("limit") && parameters.containsKey("offset")) {
      add(tests, "pages neither overlap nor leave gaps", () -> {
        for (int i = 0; i < 3; i++) create(path, first);
        List<String> all = search(path, parameters, "offset=0").findValuesAsText("id");
        List<String> pages = new ArrayList<>();
        for (int offset = 0; offset < all.size(); offset += 2) {
          var page = http.send("GET", path + "?limit=2&offset=" + offset, "");
          assertTrue(page.body().size() <= 2);
          pages.addAll(page.body().findValuesAsText("id"));
          page.headers().firstValue("X-Total-Count").ifPresent(total ->
              assertEquals(all.size(), Integer.parseInt(total)));
        }
        assertEquals(all, pages);
      });
      add(tests, "the limits of 'limit' and 'offset' apply", () -> {
        JsonNode limit = parameters.get("limit");
        if (limit.has("maximum")) {
          assertEquals(400, http.send("GET", path + "?limit=" + (limit.path("maximum").asLong() + 1), "").status());
        }
        assertEquals(400, http.send("GET", path + "?limit=many", "").status());
        assertEquals(400, http.send("GET", path + "?offset=-1", "").status());
      });
    }
    if (item.has("put")) {
      add(tests, "an update replaces the item", () -> {
        String id = create(path, first).path("id").asText();
        ObjectNode expected = second.deepCopy();
        expected.put("id", id);
        assertEquals(200, http.send("PUT", path + "/" + id, second).status());
        assertEquals(Http.normalize(expected), http.send("GET", path + "/" + id, "").body());
      });
      add(tests, "an unknown id cannot be updated", () ->
          assertEquals(404, http.send("PUT", path + "/unknown", first).status()));
    }
    if (item.has("delete")) {
      add(tests, "what was deleted is gone", () -> {
        String id = create(path, first).path("id").asText();
        assertEquals(204, http.send("DELETE", path + "/" + id, "").status());
        assertEquals(404, http.send("GET", path + "/" + id, "").status());
        assertEquals(404, http.send("DELETE", path + "/" + id, "").status());
        assertFalse(ids(path).contains(id));
      });
    }
    for (String method : List.of("put", "delete")) {
      if (!item.has(method)) {
        add(tests, method.toUpperCase() + " is not offered", () ->
            assertEquals(405, http.send(method.toUpperCase(), path + "/unknown", first).status()));
      }
    }
    if (!collection.has("post")) {
      add(tests, "POST is not offered", () ->
          assertEquals(405, http.send("POST", path, "").status()));
    }
    return tests;
  }

  /** A text counts its length in code points, as JSON Schema does: an emoji is one, though Java holds it as two units. */
  private void addLengthTests(List<DynamicTest> tests, String path, JsonNode first, String name, JsonNode property) {
    if (!property.has("maxLength") || property.path("readOnly").asBoolean()) return;
    int longest = property.path("maxLength").asInt();
    add(tests, "'" + name + "' holds " + longest + " emoji, counted in code points", () ->
        assertNotEquals(400, http.send("POST", path, withText(first, name, longest)).status()));
    add(tests, "'" + name + "' refuses " + (longest + 1) + " emoji", () ->
        assertEquals(400, http.send("POST", path, withText(first, name, longest + 1)).status()));
  }

  private static ObjectNode withText(JsonNode first, String name, int emoji) {
    ObjectNode item = first.deepCopy();
    item.put(name, EMOJI.repeat(emoji));
    return item;
  }

  static void add(List<DynamicTest> tests, String name, Executable test) {
    tests.add(dynamicTest(name, test));
  }

  ObjectNode create(String path, JsonNode item) throws Exception {
    Http.Answer answer = http.send("POST", path, item);
    assertEquals(201, answer.status(), () -> "" + answer.body());
    ObjectNode created = (ObjectNode) answer.body();
    // The answer has everything that was sent. It may have more, such as the id and the state.
    for (var sent : Http.normalize(item).properties()) {
      assertEquals(sent.getValue(), created.path(sent.getKey()), sent.getKey());
    }
    assertFalse(created.path("id").asText().isEmpty());
    return created;
  }

  List<String> ids(String path) throws Exception {
    List<String> ids = new ArrayList<>();
    while (true) {
      // Follows the pages if there are any.
      JsonNode page = http.send("GET", ids.isEmpty() ? path : path + "?offset=" + ids.size(), "").body();
      if (!page.isArray() || page.isEmpty()) return ids;
      ids.addAll(page.findValuesAsText("id"));
    }
  }

  /** Searches with the largest page the contract allows. */
  private JsonNode search(String path, Map<String, JsonNode> parameters, String query) throws Exception {
    JsonNode maximum = parameters.getOrDefault("limit", MissingNode.getInstance()).path("maximum");
    Http.Answer answer = http.send(
        "GET", path + "?" + query + (maximum.isMissingNode() ? "" : "&limit=" + maximum), "");
    assertEquals(200, answer.status(), () -> "" + answer.body());
    return answer.body();
  }

  private static int compare(JsonNode a, JsonNode b) {
    return a.isNumber() ? a.decimalValue().compareTo(b.decimalValue()) : a.asText().compareTo(b.asText());
  }

  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }
}
