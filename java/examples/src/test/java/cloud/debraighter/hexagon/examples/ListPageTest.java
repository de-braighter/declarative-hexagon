package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** A person enters a list on the page, and what the page has no fields for is still there afterwards. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class ListPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Baskets, version: 1.0.0 }
      paths:
        /baskets:
          get:
            responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Basket" } } } } } }
          post:
            requestBody: { $ref: "#/components/requestBodies/Basket" }
            responses: { "201": { $ref: "#/components/responses/Basket" } }
        /baskets/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { $ref: "#/components/responses/Basket" } } }
          put:
            requestBody: { $ref: "#/components/requestBodies/Basket" }
            responses: { "200": { $ref: "#/components/responses/Basket" } }
      components:
        schemas:
          Basket:
            type: object
            required: [id, lines]
            properties:
              id: { type: string, readOnly: true }
              title: { type: string }
              lines: { type: array, minItems: 1, items: { $ref: "#/components/schemas/Line" } }
              gifts: { type: array, items: { $ref: "#/components/schemas/Gift" } }
              tags: { type: array, items: { type: string } }
              address: { type: object, properties: { street: { type: string } } }
          Line:
            type: object
            required: [sku, quantity]
            properties:
              sku: { type: string, minLength: 1 }
              quantity: { type: integer, minimum: 1 }
              unit: { type: string, enum: [piece, box] }
              urgent: { type: boolean }
          Gift: { type: object, properties: { name: { type: string } } }
        requestBodies:
          Basket: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } }
        responses:
          Basket: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } }
      """;
  private static Browser browser;

  @TempDir Path directory;

  @BeforeAll
  static void open() throws IOException {
    browser = new Browser();
  }

  @AfterAll
  static void close() throws IOException {
    browser.close();
  }

  private Path weave(String ui) throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), CONTRACT);
    Files.writeString(directory.resolve("ui.yaml"), ui);
    return Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nui: ui.yaml\nresources: { /baskets: {} }\n");
  }

  private Server start(String ui) throws IOException {
    return Start.start(weave(ui), 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker());
  }

  @Test
  void aListIsEnteredChangedAndRefusedAtItsPlace() throws IOException {
    weave("{}");
    Path scenarios = Files.writeString(directory.resolve("scenarios.yaml"), """
        scenarios:
          lines:
            - do: create
              at: /baskets
              with: { lines: [ { sku: PEN, quantity: 2, unit: box, urgent: true }, { sku: INK, quantity: 0 } ] }
              refused: { status: 400, property: lines, at: /lines/1/quantity }
            - do: create
              at: /baskets
              with: { lines: [ { quantity: 1 } ] }
              refused: { status: 400, property: lines, at: /lines/0/sku }
            - { do: create, at: /baskets, with: { lines: [] }, refused: { status: 400, property: lines, at: /lines } }
            - do: create
              at: /baskets
              with: { title: First, lines: [ { sku: PEN, quantity: 2, unit: box, urgent: true }, { sku: INK, quantity: 1 } ] }
              name: basket
              then: { lines: [ { sku: PEN, quantity: 2, unit: box, urgent: true }, { sku: INK, quantity: 1 } ] }
            - do: update
              item: basket
              with: { lines: [ { sku: INK, quantity: 3 } ], gifts: [ { name: Card }, { name: Bow } ] }
              then: { title: First, lines: [ { sku: INK, quantity: 3 } ], gifts: [ { name: Card }, { name: Bow } ] }
        """);
    List<Scenarios.Result> results = Scenarios.read(scenarios).run(
        directory.resolve("weave.yaml"), name -> Start.registry(name, new InMemoryBroker()), new PageVisit(browser));
    assertEquals(null, results.getFirst().failure());
  }

  /** Somebody else's application may put into an item what this page has no fields for. */
  @Test
  void whatThePageCannotEnterStaysAsItWas() throws Exception {
    try (Server server = start("{}")) {
      Http http = new Http(server.uri());
      String rest = "\"tags\":[\"a\",\"b\"],\"address\":{\"street\":\"Weg 1\"}";
      JsonNode made = http.send("POST", "/baskets",
          "{\"title\":\"Old\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":2,\"colour\":{\"rgb\":[1,2]}},{\"sku\":\"INK\",\"quantity\":1}]," + rest + "}").body();
      String path = "/baskets/" + made.path("id").asText();
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#" + path);
      Browser.until(() -> tab.page().find("Title (optional)", "textbox"), "there is no form").type("New");
      tab.page().find("Remove line 2", "button").click();
      tab.settle();
      tab.page().find("Save", "button").click();
      Browser.until(() -> tab.page().all("status").stream().anyMatch(one -> one.text().equals("Saved")) ? true : null, "it is not saved");
      person.leave();
      assertEquals(new ObjectMapper().readTree("{\"title\":\"New\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":2,\"colour\":{\"rgb\":[1,2]},\"urgent\":false}]," + rest
          + ",\"id\":" + made.get("id") + "}"), http.send("GET", path, "").body());
    }
  }

  @Test
  void theKeyboardIsEnough() throws Exception {
    try (Server server = start("{}")) {
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#/baskets/+");
      Browser.until(() -> tab.page().find("Save", "button"), "there is no form");
      tab.page().find("Title (optional)", "textbox").with("function () { this.focus(); }");
      walk(tab, "Line 1 Sku");
      tab.write("PEN");
      walk(tab, "Line 1 Quantity");
      tab.write("2");
      walk(tab, "Add line");
      tab.press("Enter", 13);
      assertEquals("Line 2 Sku", focused(tab), "a new entry begins at its first field");
      tab.write("INK");
      walk(tab, "Line 2 Quantity");
      tab.write("5");
      walk(tab, "Add line");
      tab.press("Enter", 13);
      walk(tab, "Line 3 Sku");
      tab.write("CAP");
      walk(tab, "Line 3 Quantity");
      tab.write("7");
      back(tab, "Remove line 2");
      tab.press("Enter", 13);
      assertEquals("Remove line 2", focused(tab), "the focus is at the entry that has moved up");
      save(tab);
      saved(tab);
      assertEquals("[{\"sku\":\"PEN\",\"quantity\":2,\"urgent\":false},{\"sku\":\"CAP\",\"quantity\":7,\"urgent\":false}]", lines(server));

      walk(tab, "Line 2 Quantity");
      tab.write("0");
      save(tab);
      Browser.until(() -> focused(tab).equals("Line 2 Quantity") ? true : null, "the mistake does not have the focus");
      assertTrue(tab.page().find("Line 2 Quantity", "spinbutton", "textbox").description().contains("minimum"), "it says why");
      tab.write("3");
      save(tab);
      saved(tab);
      person.leave();
      assertEquals("[{\"sku\":\"PEN\",\"quantity\":2,\"urgent\":false},{\"sku\":\"CAP\",\"quantity\":3,\"urgent\":false}]", lines(server));
    }
  }

  private static void save(Browser.Tab tab) {
    walk(tab, "Save");
    tab.press("Enter", 13);
    tab.settle();
  }

  /** The words disappear after a while, and stand there once more after the next time. */
  private static void saved(Browser.Tab tab) {
    Browser.until(() -> tab.page().all("status").stream().anyMatch(one -> one.text().equals("Saved")) ? true : null, "it is not saved");
  }

  private static String lines(Server server) throws Exception {
    JsonNode baskets = new Http(server.uri()).send("GET", "/baskets", "").body();
    assertTrue(!baskets.get(0).has("gifts"), "nobody has entered gifts");
    return baskets.at("/0/lines").toString();
  }

  private static void walk(Browser.Tab tab, String to) {
    for (int i = 0; i < 40; i++) {
      if (focused(tab).equals(to)) return;
      tab.press("Tab", 9);
    }
    throw new AssertionError("the key Tab does not lead to " + to);
  }

  private static void back(Browser.Tab tab, String to) {
    for (int i = 0; i < 40; i++) {
      if (focused(tab).equals(to)) return;
      tab.press("Tab", 9, true);
    }
    throw new AssertionError("Shift and Tab do not lead to " + to);
  }

  /** The name of what has the focus. */
  private static String focused(Browser.Tab tab) {
    tab.settle();
    return tab.page().all("textbox", "spinbutton", "combobox", "checkbox", "button", "link", "group").stream()
        .filter(one -> one.is("focused")).map(Browser.Tab.Thing::name).reduce((first, second) -> second).orElse("");
  }

  @Test
  void theWordsOfAnEntryCanDiffer() throws Exception {
    try (Server server = start("pages: { /baskets: { fields: { lines: { entry: Position, fields: { sku: { label: Article } } } } } }")) {
      JsonNode lines = new Http(server.uri()).send("GET", "/ui/app.json", "").body().at("/pages/0/fields/1");
      assertEquals("Position", lines.path("entry").asText());
      assertEquals("Article", lines.at("/fields/0/label").asText());
    }
    Path wrong = weave("pages: { /baskets: { fields: { lines: { fields: { skew: { label: Article } } }, tags: { entry: Tag } } } }");
    String message = assertThrows(IllegalArgumentException.class, () -> Start.start(wrong, 0, "jdbc:h2:mem:never", new InMemoryBroker())).getMessage();
    for (String expected : List.of("ui: /baskets: fields: lines: fields: the contract has no property 'skew'",
        "ui: /baskets: fields: tags: only a list of objects with single values has fields and an entry")) {
      assertTrue(message.contains(expected), message);
    }
  }
}
