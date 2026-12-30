package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** The page shows the words for the values of a choice, and numbers as the language writes them, without rounding. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class ShownValuesPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Bills, version: 1.0.0 }
      paths:
        /bills:
          get:
            parameters: [ { name: kind, in: query, schema: { type: string, enum: [open, paid] } } ]
            responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Bill" } } } } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
            responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } } }
        /bills/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } } } }
      components:
        schemas:
          Bill:
            type: object
            required: [id, kind, amount]
            properties:
              id: { type: string, readOnly: true }
              kind: { type: string, enum: [open, paid] }
              amount: { type: number }
              pieces: { type: integer }
      """;
  private static final String UI = """
      language: de-DE
      pages:
        /bills: { fields: { kind: { values: { open: Offen } }, amount: { decimals: 2 } } }
      """;
  private static Browser browser;

  @TempDir Path directory;
  private Server server;
  private Browser.Person person;
  private Browser.Tab tab;

  @BeforeAll
  static void open() throws IOException {
    browser = new Browser();
  }

  @AfterAll
  static void close() throws IOException {
    browser.close();
  }

  @BeforeEach
  void start() throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), CONTRACT);
    Files.writeString(directory.resolve("ui.yaml"), UI);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nui: ui.yaml\nresources: { /bills: {} }\n");
    server = new Server(0, Weaver.application(weave, Start.registry("jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())));
    person = browser.new Person();
  }

  @AfterEach
  void stop() {
    person.leave();
    server.close();
  }

  private void visit(String address) {
    tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#" + address);
  }

  private Browser.Tab.Thing thing(String name, String role) {
    return Browser.until(() -> tab.page().find(name, role), "there is no " + role + " '" + name + "'");
  }

  private void create(String kind, String amount, String pieces) {
    visit("/bills/+");
    choose(kind);
    thing("Amount", "spinbutton").type(amount);
    thing("Pieces (optional)", "spinbutton").type(pieces);
    thing("Save", "button").click();
    thing("Back to the list", "link");
  }

  private void choose(String words) {
    Browser.Tab.Thing choice = Browser.until(() -> tab.page().all("combobox").stream().findFirst().orElse(null), "there is no choice");
    assertTrue(choice.with("function (text) { const at = [...this.options].findIndex(one => one.text === text); if (at < 0) return false;"
        + " this.selectedIndex = at; this.dispatchEvent(new Event('change', { bubbles: true })); return true; }", words).asBoolean(), words);
  }

  private boolean shows(String text) {
    return tab.page().text().contains(text);
  }

  @Test
  void aNumberKeepsEveryDigitAndGetsItsPlaces() {
    create("Offen", "1234567.5", "1234567");
    assertTrue(shows("1.234.567,50"));
    assertTrue(shows("1234567"), "a number without decimals in ui.yaml stays as it was");
    create("Offen", "-0.125", "1");
    assertTrue(shows("-0,125"));
    create("Offen", "12345678901234.0625", "1");
    assertTrue(shows("12.345.678.901.234,0625"));
  }

  @Test
  void aChoiceShowsItsWordsAndSendsItsValue() {
    create("Offen", "1", "1");
    assertTrue(shows("Offen"));
    create("paid", "2", "1");
    assertTrue(shows("paid"), "a value without words shows as it is");
    visit("/bills");
    choose("Offen");
    thing("Search", "button").click();
    Browser.until(() -> tab.value("location.hash").asText().equals("#/bills?kind=open") ? true : null, "the search does not send the value");
    Browser.until(() -> tab.page().all("row").size() == 2 ? true : null, "the list is not narrowed");
    assertEquals(List.of("Offen", "1,00", "1"), tab.page().all("cell").stream().map(Browser.Tab.Thing::text).toList());
  }
}
