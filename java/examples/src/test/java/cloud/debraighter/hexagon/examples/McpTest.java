package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.Mcp.JSON;
import static cloud.debraighter.hexagon.examples.Mcp.META;
import static cloud.debraighter.hexagon.examples.Mcp.MODERN;
import static cloud.debraighter.hexagon.examples.Mcp.message;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.shop.Shop;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** An agent finds the operations of an application as tools, and is held to the same promises as everybody else. */
class McpTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final InventedPersons PERSONS = new InventedPersons(Map.of("None", Set.of(), "Sam", Set.of("STAFF"),
      "Lea", Set.of("LEAD"), "Fay", Set.of("FINANCE"), "Kim", Set.of("FINANCE", "LEAD")));

  /** Every operation of the expenses. */
  private static final List<String> ALL = List.of("expenses_list", "expenses_create", "expenses_read", "expenses_update", "expenses_delete",
      "expenses_approve", "expenses_pay", "policies_list", "policies_read", "policies_create");

  private static Registry registry() {
    return Library.code(Start.registry(UUID.randomUUID().toString(), new InMemoryBroker())).with(Shop::register).with(McpDoor.aspect());
  }

  private static Mcp agent(Path weave, String person) throws IOException {
    return new Mcp(new RestEndpoint(Weaver.application(weave, registry().signIn(PERSONS))), person == null ? null : PERSONS.bearer(person));
  }

  private static Mcp agent(String example) throws IOException {
    return agent(EXAMPLES.resolve(example + "/weave.yaml"), null);
  }

  /** The same application for another person. */
  private static Mcp as(Mcp agent, String person) {
    return new Mcp(agent.endpoint(), PERSONS.bearer(person));
  }

  private static ObjectNode object() {
    return JSON.createObjectNode();
  }

  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "library", "orders"})
  void theExampleKeepsItsPromisesToAnAgent(String example) throws IOException {
    List<Scenarios.Result> results = Scenarios.read(EXAMPLES.resolve(example + "/scenarios.yaml")).run(EXAMPLES.resolve(example + "/weave.yaml"),
        name -> Library.code(Start.registry(name, new InMemoryBroker())).with(McpDoor.aspect()), new ToolVisit());
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  // The version of 2026-07-28.

  @Test
  void theDoorSaysWhatItSpeaks() throws IOException {
    Mcp.Answer answer = agent("tasks").send(message("server/discover", object()));
    JsonNode result = answer.body().get("result");
    assertEquals(200, answer.status());
    assertEquals(MODERN, result.path("supportedVersions").path(0).asText());
    assertTrue(result.path("capabilities").has("tools"));
    assertEquals("complete", result.path("resultType").asText());
    assertTrue(result.path("ttlMs").isInt() && result.path("cacheScope").asText().equals("private"));
    assertEquals("declarative-hexagon", result.path("_meta").path(META + "serverInfo").path("name").asText());
  }

  @Test
  void theToolsHaveAnOrderAndBelongToOnePerson() throws IOException {
    Mcp agent = agent("library");
    Mcp.Answer answer = agent.send(message("tools/list", object()));
    assertEquals(answer.body(), agent.send(message("tools/list", object())).body());
    assertEquals("private", answer.body().path("result").path("cacheScope").asText());
    assertEquals("no-store", answer.headers().get("Cache-Control"));
    assertEquals(List.of("books_list", "books_create", "books_read", "books_update", "books_delete"),
        agent.tools().keySet().stream().filter(name -> name.startsWith("books_")).toList());
    assertTrue(agent.tools().containsKey("loans_approve"));
    JsonNode approve = agent.tools().get("loans_approve");
    assertTrue(approve.get("description").asText().contains("Possible while status is requested. Afterwards it is active."), approve::toString);
    assertTrue(agent.tools().get("books_update").get("description").asText().contains("replaces the whole item"));
    assertTrue(agent.tools().get("books_read").path("annotations").path("readOnlyHint").asBoolean());
    assertTrue(agent.tools().get("books_delete").path("annotations").path("destructiveHint").asBoolean());
  }

  @Test
  void aToolSaysWhatAnAgentCannotSeeFromTheOthers() throws IOException {
    String missing = "What has no tool here does not exist, or this person may not do it.";
    Mcp expenses = agent(EXAMPLES.resolve("expenses/weave.yaml"), "Sam");
    assertTrue(expenses.tools().get("expenses_list").get("description").asText().endsWith(missing));
    assertFalse(expenses.tools().get("expenses_create").get("description").asText().contains("Nothing deletes it"));
    Mcp library = agent("library");
    assertFalse(library.tools().get("books_list").get("description").asText().contains(missing), "everybody may do everything");
    assertTrue(library.tools().get("loans_create").get("description").asText().contains("Nothing deletes it again"));
  }

  @Test
  void aCallAnswersTheItemInTwoForms() throws IOException {
    Mcp agent = agent("tasks");
    JsonNode created = agent.call("tasks_create", "{\"values\":{\"title\":\"First\"}}");
    assertFalse(created.get("isError").asBoolean());
    String id = created.path("structuredContent").path("item").path("id").asText();
    JsonNode read = agent.call("tasks_read", "{\"id\":\"" + id + "\"}");
    assertEquals("First", read.path("structuredContent").path("item").path("title").asText());
    assertFalse(read.path("structuredContent").path("version").asText().isEmpty());
    assertEquals(read.get("structuredContent"), JSON.readTree(read.path("content").path(0).path("text").asText()));
    assertEquals(1, agent.call("tasks_list", "{}").path("structuredContent").path("items").size());
  }

  @Test
  void whatTheContractRefusesIsSaidSoThatAnAgentCanCorrectIt() throws IOException {
    Mcp agent = as(agent("expenses"), "Sam");
    JsonNode refused = agent.call("expenses_create", "{\"values\":{\"title\":\"Train\",\"amount\":0}}");
    assertTrue(refused.get("isError").asBoolean());
    assertEquals(400, refused.path("structuredContent").path("status").asInt());
    assertEquals("amount", refused.path("structuredContent").path("errors").path(0).path("property").asText());
    JsonNode beside = agent.call("expenses_create", "{\"title\":\"Train\",\"amount\":1}").get("structuredContent");
    assertTrue(beside.path("detail").asText().contains("'title' belongs into 'values'"), beside::toString);
  }

  @Test
  void aChangeNeedsTheVersionThatWasRead() throws IOException {
    Mcp agent = agent("tasks");
    String id = agent.call("tasks_create", "{\"values\":{\"title\":\"First\"}}").path("structuredContent").path("item").path("id").asText();
    String change = "{\"id\":\"" + id + "\",\"values\":{\"title\":\"Second\"}";
    JsonNode missing = agent.call("tasks_update", change + "}").get("structuredContent");
    assertEquals("version", missing.path("errors").path(0).path("property").asText());
    assertEquals(412, agent.call("tasks_update", change + ",\"version\":\"0\"}").path("structuredContent").path("status").asInt());
    String version = agent.call("tasks_read", "{\"id\":\"" + id + "\"}").path("structuredContent").path("version").asText();
    assertFalse(agent.call("tasks_update", change + ",\"version\":\"" + version + "\"}").get("isError").asBoolean());
    assertEquals(412, agent.call("tasks_update", change + ",\"version\":\"" + version + "\"}").path("structuredContent").path("status").asInt());
  }

  private static int code(Mcp.Answer answer) {
    return answer.body().path("error").path("code").asInt();
  }

  @Test
  void aToolThatDoesNotExistIsAMistakeOfTheRequest() throws IOException {
    assertEquals(-32602, code(agent("tasks").ask("tasks_burn", object())));
  }

  /** The header may be missing, wrong, or say something else than the request. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', nullValues = "-", value = {
      "mcp-protocol-version | 2025-11-25 | 400 | -32020",
      "mcp-protocol-version | -          | 400 | -32020",
      "mcp-method           | tools/list | 400 | -32020",
      "mcp-method           | -          | 400 | -32020",
      "mcp-name             | tasks_read | 400 | -32020",
      "mcp-name             | -          | 400 | -32020",
      "mcp-name             | =?base64?%%%?= | 400 | -32020",
      "origin               | https://other.example | 403 | 0",
      "origin               | null       | 403 | 0",
      "sec-fetch-site       | cross-site | 403 | 0",
      "content-type         | text/plain | 415 | 0"})
  void aHeaderHasToFitTheRequest(String name, String value, int status, int code) throws IOException {
    Mcp agent = agent("tasks");
    ObjectNode message = message("tools/call", object().put("name", "tasks_list"));
    Map<String, String> headers = agent.headers(message);
    if (value == null) headers.remove(name);
    else headers.put(name, value);
    Mcp.Answer answer = agent.send("POST", headers, message.toString());
    assertEquals(status, answer.status());
    assertEquals(code, code(answer));
  }

  @Test
  void aNameMayComeEncoded() throws IOException {
    Mcp agent = agent("tasks");
    ObjectNode message = message("tools/call", object().put("name", "tasks_list"));
    Map<String, String> headers = agent.headers(message);
    headers.put("mcp-name", "=?base64?" + Base64.getEncoder().encodeToString("tasks_list".getBytes(StandardCharsets.UTF_8)) + "?=");
    assertEquals(200, agent.send("POST", headers, message.toString()).status());
  }

  @Test
  void aRequestSaysItsVersionAndWhatItsClientCan() throws IOException {
    Mcp agent = agent("tasks");
    ObjectNode unknown = message("tools/list", object());
    ((ObjectNode) unknown.path("params").path("_meta")).put(META + "protocolVersion", "1900-01-01");
    Map<String, String> headers = agent.headers(unknown);
    headers.put("mcp-protocol-version", "1900-01-01");
    Mcp.Answer answer = agent.send("POST", headers, unknown.toString());
    assertEquals(400, answer.status());
    assertEquals(-32022, code(answer));
    assertEquals("1900-01-01", answer.body().path("error").path("data").path("requested").asText());
    assertEquals(MODERN, answer.body().path("error").path("data").path("supported").path(0).asText());

    ObjectNode silent = message("tools/list", object());
    ((ObjectNode) silent.path("params").path("_meta")).remove(META + "clientCapabilities");
    assertEquals(400, agent.send(silent).status());
    assertEquals(-32602, code(agent.send(silent)));
  }

  @Test
  void whatIsNoRequestIsRefused() throws IOException {
    Mcp agent = agent("tasks");
    ObjectNode message = message("tools/list", object());
    Map<String, String> headers = agent.headers(message);
    for (var wrong : Map.of("{", -32700, "[" + message + "," + message + "]", -32600, "{\"id\":1,\"method\":\"ping\"}", -32600, "", -32600).entrySet()) {
      Mcp.Answer answer = agent.send("POST", headers, wrong.getKey());
      assertEquals(400, answer.status(), wrong.getKey());
      assertEquals(wrong.getValue(), code(answer), wrong.getKey());
    }
    Mcp.Answer unknown = agent.send(message("resources/list", object()));
    assertEquals(404, unknown.status());
    assertEquals(-32601, code(unknown));
    ObjectNode notification = message("notifications/something", object());
    notification.remove("id");
    Mcp.Answer heard = agent.send(notification);
    assertEquals(202, heard.status());
    assertNull(heard.body());
    for (String method : List.of("GET", "DELETE")) assertEquals(405, agent.send(method, Map.of("host", "localhost"), "").status());
    assertEquals(413, agent.send("POST", headers, "\"" + "x".repeat(1 << 20) + "\"").status());
  }

  // The versions before.

  @ParameterizedTest
  @CsvSource(nullValues = "-", value = {"2025-11-25, 2025-11-25", "2025-06-18, 2025-06-18", "2025-06-18, -", "2024-11-05, 2025-11-25"})
  void aClientOfTodayOpensWithARequestOfItsOwn(String asked, String header) throws IOException {
    Mcp agent = agent("tasks");
    Map<String, String> headers = new HashMap<>(Map.of("host", "localhost:8080", "content-type", "application/json"));
    Mcp.Answer opened = agent.send("POST", headers, "{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"" + asked
        + "\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}}");
    assertEquals(200, opened.status());
    assertEquals("a", opened.body().path("id").asText());
    assertEquals(asked.equals("2024-11-05") ? "2025-11-25" : asked, opened.body().path("result").path("protocolVersion").asText());
    assertTrue(opened.headers().keySet().stream().noneMatch(name -> name.equalsIgnoreCase("Mcp-Session-Id")));
    if (header != null) headers.put("mcp-protocol-version", header);
    assertEquals(202, agent.send("POST", headers, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}").status());
    assertEquals(object(), agent.send("POST", headers, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}").body().get("result"));
    assertTrue(agent.send("POST", headers, "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}").body().path("result").path("tools").size() > 5);
    JsonNode called = agent.send("POST", headers,
        "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"tasks_list\",\"arguments\":{}}}").body().get("result");
    assertTrue(called.get("structuredContent").isObject() && !called.get("isError").asBoolean(), called::toString);
  }

  @Test
  void onlyTheNamesOfThisMachineAreAnswered() throws Exception {
    try (Server server = new Server(0, Weaver.application(EXAMPLES.resolve("tasks/weave.yaml"), registry()));
        Socket socket = new Socket("localhost", server.uri().getPort())) {
      socket.getOutputStream().write("POST /mcp HTTP/1.1\r\nHost: other.example\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.UTF_8));
      assertTrue(new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8).startsWith("HTTP/1.1 421"));
    }
  }

  // Who may do what.

  /** The table of the expenses: what somebody may do is offered and works, and everything else is neither. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', nullValues = "-", value = {
      "-    | policies_list policies_read",
      "None | policies_list policies_read expenses_read",
      "Sam  | policies_list policies_read expenses_read expenses_list expenses_create expenses_update expenses_delete",
      "Lea  | policies_list policies_read expenses_read expenses_list expenses_delete expenses_approve policies_create",
      "Fay  | policies_list policies_read expenses_read expenses_list",
      "Kim  | policies_list policies_read expenses_read expenses_list expenses_delete expenses_approve expenses_pay policies_create"})
  void anAgentMayDoWhatItsPersonMay(String person, String offered) throws IOException {
    Mcp nobody = agent("expenses");
    Mcp agent = person == null ? nobody : as(nobody, person);
    assertEquals(Set.of(offered.split(" ")), agent.tools().keySet());
    for (String tool : ALL) {
      String resource = tool.substring(0, tool.indexOf('_'));
      String id = "expenses".equals(resource) ? as(nobody, "Sam").call("expenses_create", "{\"values\":{\"title\":\"T\",\"amount\":1}}")
          .path("structuredContent").path("item").path("id").asText()
          : as(nobody, "Lea").call("policies_create", "{\"values\":{\"title\":\"T\"}}").path("structuredContent").path("item").path("id").asText();
      if (tool.equals("expenses_pay")) assertFalse(as(nobody, "Lea").call("expenses_approve", "{\"id\":\"" + id + "\"}").get("isError").asBoolean());
      ObjectNode arguments = object();
      if (!tool.endsWith("_list") && !tool.endsWith("_create")) arguments.put("id", id);
      if (tool.endsWith("_create") || tool.endsWith("_update")) {
        arguments.putObject("values").put("title", "New").setAll(tool.startsWith("e") ? object().put("amount", 2) : object());
      }
      JsonNode before = as(nobody, "Sam").call("expenses_list", "{}");
      JsonNode answer = agent.call(tool, arguments);
      if (agent.tools().containsKey(tool)) {
        assertFalse(answer.get("isError").asBoolean(), () -> tool + answer);
      } else {
        assertEquals(person == null ? 401 : 403, answer.path("structuredContent").path("status").asInt(), tool);
        assertEquals(before, as(nobody, "Sam").call("expenses_list", "{}"), tool);
        // Nothing is said about what else is wrong.
        for (String wrong : List.of("{\"other\":1}", "{\"values\":\"x\"}", "{\"id\":3,\"values\":[1]}", "{\"values\":null}")) {
          assertEquals(answer.path("structuredContent"), agent.call(tool, wrong).path("structuredContent"), () -> tool + wrong);
        }
      }
    }
  }

  @Test
  void aPersonNeedsTheKeyAndACookieIsNoneOfIt() throws IOException {
    Mcp agent = agent("expenses");
    ObjectNode message = message("tools/list", object());
    String right = PERSONS.bearer("Sam");
    for (String wrong : List.of("Bearer Sam", "Bearer .Sam", right + "x", "Bearer", "Basic " + right.substring(7) + "%", "")) {
      Map<String, String> headers = agent.headers(message);
      headers.put("authorization", wrong);
      Mcp.Answer answer = agent.send("POST", headers, message.toString());
      assertEquals(401, answer.status(), wrong);
      assertEquals("Bearer", answer.headers().get("WWW-Authenticate"));
    }
    String key = PERSONS.start().replaceFirst(".*key=", "");
    String cookie = PERSONS.answer(new SignIn.Request("GET", "/sign-in", "key=" + key, Map.of())).headers().get("Set-Cookie").split(";")[0];
    Map<String, String> headers = agent.headers(message);
    headers.put("cookie", cookie + ".Sam");
    assertEquals(2, agent.send("POST", headers, message.toString()).body().path("result").path("tools").size());
    headers.put("authorization", right);
    headers.put("x-forwarded-for", "10.0.0.1");
    assertEquals(403, agent.send("POST", headers, message.toString()).status());
  }

  /** An id is an id and never a way to something else. */
  @ParameterizedTest
  @ValueSource(strings = {"../books", "a/approve", "?limit=1", "a%2Fapprove", "%2e%2e", "", " ", "loans", "/loans"})
  void anIdLeadsNowhereElse(String id) throws IOException {
    for (String example : List.of("library", "tasks")) {
      Mcp agent = agent(example);
      agent.tools().forEach((name, tool) -> {
        JsonNode properties = tool.path("inputSchema").path("properties");
        if (!properties.has("id")) return;
        ObjectNode arguments = object().put("id", id);
        if (properties.has("version")) arguments.put("version", "1");
        if (properties.has("values")) properties.path("values").path("required").forEach(one -> arguments.withObject("/values").put(one.asText(),
            properties.path("values").path("properties").path(one.asText()).path("type").asText()));
        try {
          JsonNode answer = agent.call(name, arguments);
          assertTrue(answer.get("isError").asBoolean(), () -> name + answer);
          int status = answer.path("structuredContent").path("status").asInt();
          assertTrue(status == 404 || status == 400, () -> name + answer);
        } catch (IOException e) {
          throw new AssertionError(e);
        }
      });
    }
  }

  // Names and schemas.

  @Test
  void everyOperationHasANameOfItsOwn(@TempDir Path directory) throws IOException {
    String item = "content: { application/json: { schema: { $ref: \"#/components/schemas/Thing\" } } }";
    String create = "    post: { requestBody: { " + item + " }, responses: { \"201\": { description: OK, " + item + " } } }\n";
    String id = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]\n";
    String input = "requestBody: { required: true, content: { application/json: { schema: { type: object, required: [id], properties: { id: { type: string },"
        + " version: { type: string } } } } } }, ";
    String action = "    post: { " + input + "responses: { \"200\": { description: OK, " + item + " } } }\n";
    Files.writeString(directory.resolve("openapi.yaml"), "openapi: 3.1.0\ninfo: { title: Names, version: 1.0.0 }\npaths:\n"
        + "  /a-b/c:\n" + create + "  /a-b/c/{id}/create:\n" + id + action + "  /a/b-c:\n" + create + "  /a_b/c:\n" + create + "  /a/b_c:\n" + create
        + "  /" + "long".repeat(20) + ":\n" + create + """
        components:
          schemas:
            Thing:
              type: object
              required: [id]
              properties:
                id: { type: string, readOnly: true }
                note: { type: string, readOnly: true }
                version: { type: string, x-mcp-header: Version }
                seen: { type: string, readOnly: true }
                state: { type: string, readOnly: true, enum: [new, old], default: new }
        """);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nresources:\n"
        + "  /a-b/c: { table: one, state: state, actions: { create: { from: new, to: old, set: { seen: id, note: version } } } }\n"
        + "  /a/b-c: { table: two }\n  /a_b/c: { table: three }\n  /a/b_c: { table: four }\n  /" + "long".repeat(20) + ": { table: five }\n");
    Mcp agent = agent(weave, null);
    List<String> names = new ArrayList<>(agent.tools().keySet());
    assertEquals(6, names.size(), names::toString);
    assertTrue(names.stream().allMatch(name -> name.matches("[A-Za-z0-9_-]{1,64}")), names::toString);
    assertFalse(agent.tools().toString().contains("x-mcp-header"));
    Map<String, String> ids = new TreeMap<>();
    for (String name : names) {
      if (agent.tools().get(name).path("inputSchema").path("properties").has("id")) continue;
      JsonNode made = agent.call(name, "{\"values\":{\"version\":\"mine\"}}").path("structuredContent").path("item");
      assertEquals("mine", made.path("version").asText());
      ids.put(name, made.path("id").asText());
    }
    String act = names.stream().filter(name -> !ids.containsKey(name)).findFirst().orElseThrow();
    long done = ids.values().stream().filter(made -> {
      try {
        JsonNode answer = agent.call(act, object().put("id", made).set("values", object().put("id", "given").put("version", "two")));
        assertTrue(answer.get("isError").asBoolean() || answer.path("structuredContent").path("item").path("seen").asText().equals("given")
            && answer.path("structuredContent").path("item").path("note").asText().equals("two"), answer::toString);
        return !answer.get("isError").asBoolean();
      } catch (IOException e) {
        throw new AssertionError(e);
      }
    }).count();
    assertEquals(1, done, "the action belongs to one resource");
  }

  /** Every schema can be understood without the contract, and says no more than the contract. */
  @Test
  void everySchemaStandsAlone() throws IOException {
    var schemas = JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(SchemaLocation.of("https://json-schema.org/draft/2020-12/schema"));
    for (String example : List.of("expenses", "tasks", "library", "shop", "desk", "orders")) {
      Path weave = EXAMPLES.resolve(example + "/weave.yaml");
      for (String person : new String[] {null, "Sam", "Kim"}) {
        Mcp agent = agent(weave, person);
        String all = agent.tools().values().toString();
        assertFalse(all.contains("#/components") || all.contains("\"readOnly\""), example);
        agent.tools().forEach((name, tool) -> {
          assertEquals(Set.of(), schemas.validate(tool.get("inputSchema")), name);
          assertEquals("object", tool.path("inputSchema").path("type").asText());
        });
      }
    }
  }

  // Parts, hidden calls and other neighbours.

  @Test
  void thePartsAreThere() throws IOException {
    var application = Weaver.application(EXAMPLES.resolve("lending/weave.yaml"), part -> {
      Registry code = Library.code(Start.registry(UUID.randomUUID() + part, new InMemoryBroker()));
      return part.isEmpty() ? code.with(McpDoor.aspect()) : part.equals("library") ? Library.code(Start.part(UUID.randomUUID() + part, new InMemoryBroker()))
          : Start.part(UUID.randomUUID() + part, new InMemoryBroker());
    });
    Mcp agent = new Mcp(new RestEndpoint(application), null);
    assertTrue(agent.tools().containsKey("library_loans_approve"), () -> "" + application.hidden());
    JsonNode book = agent.call("library_books_create", "{\"values\":{\"title\":\"Dune\",\"year\":1965}}");
    assertFalse(book.get("isError").asBoolean(), book::toString);
    assertEquals(1, agent.call("library_books_list", "{}").path("structuredContent").path("items").size());
  }

  @Test
  void aHiddenCallIsLikeOneThatDoesNotExist(@TempDir Path directory) throws IOException {
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "parts:\n  tasks: { use: " + EXAMPLES.resolve("tasks/weave.yaml")
        + ", at: /inside }\nhide: [ 'DELETE /inside/tasks/{id}' ]\n");
    var application = Weaver.application(weave, part -> part.isEmpty() ? new Registry(McpDoor.aspect()) : Start.part("" + UUID.randomUUID(), new InMemoryBroker()));
    Mcp agent = new Mcp(new RestEndpoint(application), null);
    assertTrue(agent.tools().containsKey("inside_tasks_update"));
    assertFalse(agent.tools().containsKey("inside_tasks_delete"));
    assertTrue(agent.tools().get("inside_tasks_create").get("description").asText().contains("Nothing deletes it again"));
    String hidden = agent.ask("inside_tasks_delete", object().put("id", "1")).body().path("error").toString();
    assertEquals(agent.ask("inside_tasks_burn", object().put("id", "1")).body().path("error").toString().replace("burn", "delete"), hidden);
  }

  @Test
  void nobodyHearsWhatWentWrongInside() throws IOException {
    Registry registry = registry();
    registry.hook("broken", ObjectNode.class, ObjectNode.class, call -> {
      throw new IllegalStateException("the secret");
    });
    Path directory = Files.createTempDirectory("broken");
    Files.copy(EXAMPLES.resolve("tasks/openapi.yaml"), directory.resolve("openapi.yaml"));
    String weave = Files.readString(EXAMPLES.resolve("tasks/weave.yaml"));
    Files.writeString(directory.resolve("weave.yaml"), weave.replaceFirst("(  /tasks:\n)", "$1    hooks: { usecase.beforeCreate: broken }\n"));
    Mcp agent = new Mcp(new RestEndpoint(Weaver.application(directory.resolve("weave.yaml"), registry)), null);
    JsonNode answer = agent.call("tasks_create", "{\"values\":{\"title\":\"First\"}}");
    assertTrue(answer.get("isError").asBoolean());
    assertEquals("{\"status\":500,\"detail\":\"Internal error\"}", answer.get("structuredContent").toString());
  }

  @Test
  void whoCallsWithoutEndHasToWait() throws IOException {
    Mcp agent = agent("expenses");
    for (int call = 0; call < 600; call++) assertEquals(200, agent.ask("policies_list", object()).status());
    Mcp.Answer answer = agent.ask("policies_list", object());
    assertEquals(429, answer.status());
    assertTrue(Integer.parseInt(answer.headers().get("Retry-After")) > 0);
    assertEquals(200, as(agent, "Sam").ask("policies_list", object()).status(), "somebody else does not");
  }

  /** The names of two persons can be the same, but not what they have left. */
  @Test
  void whoHasTheSameNameIsStillSomebodyElse() throws IOException {
    SignIn twins = new SignIn() {
      @Override
      public Person person(Request request) {
        return null;
      }

      @Override
      public Person agent(Request request) {
        return new Person() {
          @Override
          public String name() {
            return "Sam";
          }

          @Override
          public String id() {
            return request.headers().get("authorization");
          }

          @Override
          public boolean has(String role) {
            return false;
          }
        };
      }
    };
    RestEndpoint endpoint = new RestEndpoint(Weaver.application(EXAMPLES.resolve("expenses/weave.yaml"), registry().signIn(twins)));
    Mcp busy = new Mcp(endpoint, "one");
    for (int call = 0; call < 600; call++) busy.ask("policies_list", object());
    assertEquals(429, busy.ask("policies_list", object()).status());
    assertEquals(200, new Mcp(endpoint, "other").ask("policies_list", object()).status());
  }

  @Test
  void aNumberThatNobodyCanCountToIsRefused(@TempDir Path directory) throws IOException {
    String contract = Files.readString(EXAMPLES.resolve("library/openapi.yaml")).replace(", maximum: 9223372036854775807", "");
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    for (String file : List.of("weave.yaml", "asyncapi.yaml")) Files.copy(EXAMPLES.resolve("library").resolve(file), directory.resolve(file));
    Mcp agent = agent(directory.resolve("weave.yaml"), null);
    for (String number : List.of("18446744073709551616", "9223372036854775808", "18446744073709551617.0", "1e19", "1e400", "1e1000000", "1e999999999")) {
      JsonNode answer = agent.callAsWritten("books_list", "{\"offset\":" + number + "}");
      assertEquals(400, answer.path("structuredContent").path("status").asInt(), () -> number + answer);
      assertFalse(answer.toString().contains("minimum"), answer::toString);
    }
    // The same number may be written in other ways.
    for (String number : List.of("0", "0.0", "0e5")) {
      assertFalse(agent.callAsWritten("books_list", "{\"offset\":" + number + "}").path("isError").asBoolean(), number);
    }
  }

  @Test
  void aNumberThatCannotBeWrittenAgainIsRefusedBeforeItIsKept() throws IOException {
    Mcp sam = agent(EXAMPLES.resolve("expenses/weave.yaml"), "Sam");
    for (String amount : List.of("1e-20000", "1e20000", "1e999999999", "1e-999999999", "1e1001")) {
      JsonNode answer = sam.callAsWritten("expenses_create", "{\"values\":{\"title\":\"Train\",\"amount\":" + amount + "}}");
      assertEquals(400, answer.path("structuredContent").path("status").asInt(), () -> amount + answer);
    }
    assertEquals(0, sam.call("expenses_list", "{}").path("structuredContent").path("items").size());
  }

  @Test
  void theDoorNeedsItsPath(@TempDir Path directory) throws IOException {
    for (String name : List.of("openapi.yaml", "weave.yaml")) {
      Files.writeString(directory.resolve(name), Files.readString(EXAMPLES.resolve("tasks/" + name)).replace("/tasks", "/mcp"));
    }
    var problem = assertThrows(IllegalArgumentException.class, () -> agent(directory.resolve("weave.yaml"), null));
    assertTrue(problem.getMessage().contains("/mcp: the path belongs to another door"), problem::getMessage);
    var without = Weaver.application(directory.resolve("weave.yaml"), Start.registry("" + UUID.randomUUID(), new InMemoryBroker()));
    assertEquals(200, new RestEndpoint(without).handle(new RestEndpoint.Request("GET", "/mcp", null, Map.of(), new byte[0])).status());
  }
}
