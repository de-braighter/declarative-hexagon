package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** An item shows its own history below itself, the latest change first, and that of no other item. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class HistoryPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Bills, version: 1.0.0 }
      paths:
        /bills:
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Bill" } } } } } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
            responses: { "201": { $ref: "#/components/responses/Bill" } }
        /bills/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { $ref: "#/components/responses/Bill" } } }
          put:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
            responses: { "200": { $ref: "#/components/responses/Bill" } }
        /bill-changes:
          get:
            parameters:
              - { name: bill, in: query, schema: { type: string } }
              - { name: sort, in: query, schema: { type: string, enum: [at, -at] } }
            responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Change" } } } } } }
      components:
        responses:
          Bill: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
        schemas:
          Bill:
            type: object
            required: [id, customer, amount]
            properties:
              id: { type: string, readOnly: true }
              customer: { type: string }
              amount: { type: integer }
          Change:
            type: object
            required: [id, bill, at, what, changed]
            properties:
              id: { type: string, readOnly: true }
              bill: { type: string, readOnly: true }
              at: { type: string, format: date-time, readOnly: true }
              what: { type: string, readOnly: true }
              changed: { type: array, items: { type: string }, readOnly: true }
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      ui: ui.yaml
      resources:
        /bills: {}
        /bill-changes: { history: { of: /bills, item: bill, at: at, what: what, changed: changed } }
      """;
  private static final String PAGE = """
      pages:
        /bills: { lists: [ { list: /bill-changes, by: bill, where: { sort: -at }, label: History } ] }
        /bill-changes: { menu: false, list: [what, changed, at] }
      """;
  private static final int COLUMNS = 3;

  @TempDir Path directory;
  private Browser.Tab tab;

  @Test
  void anItemShowsItsOwnHistoryBelowItself() throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), CONTRACT);
    Files.writeString(directory.resolve("ui.yaml"), PAGE);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), WEAVE);
    try (Browser browser = new Browser();
        Server server = Start.start(weave, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Browser.Person person = browser.new Person();
      tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#/bills/+");
      assertNull(tab.page().find("History", "heading"), "a new item has no history yet");
      create("Ada", 1);
      thing("Back to the list", "link").click();
      thing("New", "link").click();
      create("Ben", 2);
      thing("Customer", "textbox").type("Benno");
      thing("Save", "button").click();
      List<String> cells = Browser.until(() -> {
        List<String> shown = tab.page().all("cell").stream().map(Browser.Tab.Thing::text).toList();
        return shown.size() == 2 * COLUMNS ? shown : null;
      }, "the change is not in the history");
      assertEquals(List.of("update", "customer"), cells.subList(0, 2));
      assertEquals(List.of("create", "customer, amount"), cells.subList(COLUMNS, COLUMNS + 2));
      assertTrue(!cells.get(2).isEmpty() && !cells.get(2).endsWith("Z"), cells.get(2));
      person.leave();
    }
  }

  private void create(String customer, int amount) {
    thing("Customer", "textbox").type(customer);
    thing("Amount", "spinbutton").type(String.valueOf(amount));
    thing("Save", "button").click();
    thing("History", "heading");
  }

  private Browser.Tab.Thing thing(String name, String role) {
    return Browser.until(() -> tab.page().find(name, role), "there is no " + role + " '" + name + "'");
  }
}
