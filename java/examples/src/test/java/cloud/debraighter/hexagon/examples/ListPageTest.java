package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
    return weave(ui, CONTRACT);
  }

  private Path weave(String ui, String contract) throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), contract);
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
      assertEquals(new ObjectMapper().readTree("{\"title\":\"New\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":2,\"colour\":{\"rgb\":[1,2]}}]," + rest
          + ",\"id\":" + made.get("id") + "}"), http.send("GET", path, "").body());
    }
  }

  /** Whoever changes the title has not said anything about the rest. */
  @Test
  void whatNobodyHasChangedIsSentAsItWas() throws Exception {
    String contract = CONTRACT
        .replace("tags: { type: array, items: { type: string } }", "tags: { type: array, items: { type: integer } }\n        share: { type: number }")
        .replace("urgent: { type: boolean }", "urgent: { type: boolean }\n        note: { type: string }\n        price: { type: number }\n        box: { type: [string, \"null\"] }")
        .replace("required: [sku, quantity]", "required: [sku, quantity, box]")
        .replace("gifts: { type: array, items:", "gifts: { type: array, minItems: 1, items:");
    try (Server server = Start.start(weave("{}", contract), 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http http = new Http(server.uri());
      String rest = "\"tags\":[9007199254740993,9223372036854775807],\"address\":{\"n\":0.1234567890123456789},\"share\":0.1234567890123456789,";
      String first = "{\"sku\":\"two\\nlines\",\"quantity\":2,\"note\":\"\",\"price\":0.1234567890123456789,\"box\":null,\"serial\":9007199254740993}";
      String second = "{\"sku\":\"INK\",\"quantity\":1,\"box\":\"a\",\"far\":1e400}";
      JsonNode made = http.send("POST", "/baskets",
          "{\"title\":\"Old\"," + rest + "\"gifts\":[{\"name\":\"Card\"}],\"lines\":[" + first + "," + second + "]}").body();
      String path = "/baskets/" + made.path("id").asText();
      String before = text(server, path);
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#" + path);
      Browser.until(() -> tab.page().find("Title (optional)", "textbox"), "there is no form").type("New");
      tab.page().find("Save", "button").click();
      saved(tab);
      assertEquals(before.replace("Old", "New"), text(server, path));

      // The page is drawn anew with the title that is stored now.
      Browser.until(() -> tab.page().find("Title (optional)", "textbox").with("function () { return this.value; }").asText().equals("New")
          && tab.page().find("Save", "button") != null ? true : null, "it is not drawn anew");
      tab.settle();
      tab.page().find("Remove gift 1", "button").click();
      tab.page().find("Save", "button").click();
      Browser.until(() -> tab.page().find("Remove gift 1", "button") == null && tab.page().find("Save", "button") != null
          && tab.page().all("status").stream().anyMatch(one -> one.text().equals("Saved")) ? true : null, "the last gift cannot be taken away");
      assertTrue(!http.send("GET", path, "").body().has("gifts"));
      person.leave();
    }
  }

  /** With a second resource to choose from, of which one part of the list holds a single item. */
  private static String withProducts(String contract) {
    return contract.replace("components:\n  schemas:\n", """
          /products:
            get:
              parameters: [ { name: limit, in: query, schema: { type: integer, maximum: 1 } }, { name: offset, in: query, schema: { type: integer } }, { name: q, in: query, schema: { type: string } } ]
              responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Product" } } } } } }
            post:
              requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Product" } } } }
              responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Product" } } } } }
        components:
          schemas:
            Product: { type: object, required: [id], properties: { id: { type: string, readOnly: true }, name: { type: string } } }
        """);
  }

  /** The numbers are the ones that a browser would round, and the choice is one that the search does not find. */
  @Test
  void whatSomebodyEntersIsSentAsItStandsThere() throws Exception {
    String contract = withProducts(CONTRACT.replace("title: { type: string }", "title: { type: string }\n        share: { type: number }\n        count: { type: integer }\n        ref: { type: string }\n        open: { type: boolean }"));
    Path weave = weave("pages: { /baskets: { fields: { ref: { from: /products } } } }", contract);
    Files.writeString(weave, Files.readString(weave).replace("/baskets: {}", "/baskets: {}, /products: {}"));
    try (Server server = Start.start(weave, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http http = new Http(server.uri());
      List<String> ids = new ArrayList<>();
      for (String name : List.of("Pen", "Ink", "Cap")) ids.add(http.send("POST", "/products", "{\"name\":\"" + name + "\"}").body().path("id").asText());
      JsonNode made = http.send("POST", "/baskets", "{\"ref\":\"" + ids.getLast() + "\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":2}]}").body();
      String path = "/baskets/" + made.path("id").asText();
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#" + path);
      Browser.until(() -> tab.page().find("Share (optional)", "spinbutton"), "there is no form").type("007.1234567890123456789");
      tab.page().find("Count (optional)", "spinbutton").type("9007199254740993");
      Browser.Tab.Thing open = tab.page().find("Open", "checkbox");
      open.click();
      open.click();
      // The search has begun and its answer is late, so nobody may lose the choice by saving now.
      Browser.Tab.Thing search = tab.page().find("Search Ref", "searchbox");
      search.with("function () { window.ask = window.fetch; window.fetch = async (...all) => { if (all[1]?.method !== 'PUT') await new Promise((go) => setTimeout(go, 300)); return window.ask(...all); }; }");
      search.type("Pen");
      tab.settle();
      tab.page().find("Save", "button").click();
      saved(tab);
      String after = text(server, path);
      for (String expected : List.of("\"share\":7.1234567890123456789", "\"count\":9007199254740993", "\"ref\":\"" + ids.getLast() + "\"", "\"open\":false")) {
        assertTrue(after.contains(expected), after);
      }

      // Whoever takes the choice away and searches on has taken it away.
      drawnAnew(tab);
      tab.settle();
      tab.page().find("Ref (optional)", "combobox").with("function () { this.value = ''; this.dispatchEvent(new Event('input', { bubbles: true })); }");
      tab.page().find("Search Ref", "searchbox").type("Ink");
      Browser.until(() -> tab.page().find("Ref (optional)", "combobox").with("function () { return [...this.options].map((one) => one.text).join(); }")
          .asText().equals("Choose,Ink") ? true : null, "the search does not answer");
      tab.page().find("Save", "button").click();
      drawnAnew(tab);
      assertTrue(!http.send("GET", path, "").body().has("ref"), "the choice is back");
      person.leave();
    }
  }

  /** Only a new form has an empty search. */
  private static void drawnAnew(Browser.Tab tab) {
    Browser.until(() -> tab.page().find("Search Ref", "searchbox") instanceof Browser.Tab.Thing search
        && search.with("function () { return this.value; }").asText().isEmpty() ? true : null, "it is not drawn anew");
  }

  @Test
  void aBrowserThatRoundsSavesNoLongNumber() throws Exception {
    String contract = CONTRACT.replace("tags: { type: array, items: { type: string } }", "tags: { type: array, items: { type: integer } }");
    try (Server server = Start.start(weave("{}", contract), 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http http = new Http(server.uri());
      Browser.Person person = browser.new Person();
      for (String tag : List.of("5", "9007199254740993")) {
        JsonNode made = http.send("POST", "/baskets", "{\"title\":\"Nr. 12345678901234567890\",\"tags\":[" + tag + "],\"lines\":[{\"sku\":\"PEN\",\"quantity\":2}]}").body();
        String path = "/baskets/" + made.path("id").asText();
        Browser.Tab tab = person.open("about:blank");
        tab.before("delete JSON.rawJSON");
        tab.go("http://localhost:" + server.uri().getPort() + "/ui/#" + path);
        Browser.until(() -> tab.page().find("Title (optional)", "textbox"), "there is no form").type("New");
        tab.page().find("Save", "button").click();
        if (tag.equals("5")) saved(tab);
        else Browser.until(() -> tab.page().all("alert").stream().anyMatch(one -> one.text().contains("would round")) ? true : null, "it does not say why");
        assertEquals(tag.equals("5") ? "New" : "Nr. 12345678901234567890", http.send("GET", path, "").body().path("title").asText());
      }
      person.leave();
    }
  }

  /** As it is sent, because whoever reads the numbers may round them. */
  private static String text(Server server, String path) throws IOException {
    try (var answer = server.uri().resolve(path).toURL().openStream()) {
      return new String(answer.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /** The contract refuses it, and nobody could take it away on the page. */
  @Test
  void whatAClosedEntryNoLongerKnowsIsLeftOut() throws Exception {
    String address = "jdbc:h2:file:" + directory.resolve("data");
    String path;
    try (Server server = Start.start(weave("{}"), 0, address, new InMemoryBroker())) {
      path = "/baskets/" + new Http(server.uri()).send("POST", "/baskets",
          "{\"title\":\"Old\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":2,\"unit\":\"box\"}]}").body().path("id").asText();
    }
    String contract = CONTRACT.replace("required: [sku, quantity]", "additionalProperties: false\n      required: [sku, quantity]")
        .replace("unit: { type: string, enum: [piece, box] }", "");
    try (Server server = Start.start(weave("{}", contract), 0, address, new InMemoryBroker())) {
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#" + path);
      Browser.until(() -> tab.page().find("Title (optional)", "textbox"), "there is no form").type("New");
      tab.page().find("Save", "button").click();
      saved(tab);
      person.leave();
      assertEquals("[{\"sku\":\"PEN\",\"quantity\":2}]", new Http(server.uri()).send("GET", path, "").body().path("lines").toString());
    }
  }

  @Test
  void anEntryThatIsStillOnItsWayIsNotLost() throws Exception {
    Path weave = weave("pages: { /baskets: { fields: { lines: { fields: { sku: { from: /products } } } } } }", withProducts(CONTRACT));
    Files.writeString(weave, Files.readString(weave).replace("/baskets: {}", "/baskets: {}, /products: {}"));
    try (Server server = Start.start(weave, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http http = new Http(server.uri());
      for (String name : List.of("Pen", "Ink")) http.send("POST", "/products", "{\"name\":\"" + name + "\"}");
      Browser.Person person = browser.new Person();
      Browser.Tab tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#/baskets/+");
      Browser.Tab.Thing add = Browser.until(() -> tab.page().find("Add line", "button"), "there is no form");
      add.with("function () { window.ask = window.fetch; window.fetch = () => Promise.reject(new TypeError()); }");
      add.click();
      Browser.until(() -> tab.page().all("group").stream().anyMatch(one -> one.description().contains("cannot be reached")) ? true : null, "it says nothing");
      add.with("function () { window.fetch = async (...all) => { await new Promise((go) => setTimeout(go, 400)); return window.ask(...all); }; }");
      add.click();
      tab.page().find("Save", "button").click();
      Browser.until(() -> tab.page().find("Line 2 Quantity", "spinbutton"), "the second line is lost");
      for (String name : List.of("Line 1 Search Sku", "Line 2 Search Sku")) assertNotNull(tab.page().find(name, "searchbox"), name);
      for (String name : List.of("Line 1 Show more", "Line 2 Show more")) assertNotNull(tab.page().find(name, "button"), name);
      person.leave();
      assertEquals("[]", http.send("GET", "/baskets", "").body().toString(), "nothing was saved without it");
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
