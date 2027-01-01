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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** A person chooses several items in a list, and the page does an action with all of them in one call. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class TogetherPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Bills, version: 1.0.0 }
      paths:
        /bills:
          get: { responses: { "200": { $ref: "#/components/responses/Bills" } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
            responses: { "201": { $ref: "#/components/responses/Bill" } }
        /bills/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { $ref: "#/components/responses/Bill" } } }
        /bills/{id}/send:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          post: { responses: { "200": { $ref: "#/components/responses/Bill" } } }
        /bills/send:
          post:
            requestBody: { required: true, content: { application/json: { schema: { type: object, required: [ids], properties: {
              ids: { type: array, items: { type: string }, minItems: 1, maxItems: 2, uniqueItems: true } } } } } }
            responses: { "200": { $ref: "#/components/responses/Bills" } }
      components:
        responses:
          Bill: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
          Bills: { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Bill" } } } } }
        schemas:
          Bill:
            type: object
            required: [id, customer, amount]
            properties:
              id: { type: string, readOnly: true }
              customer: { type: string }
              amount: { type: integer }
              status: { type: string, enum: [draft, sent], default: draft, readOnly: true }
      """;
  private static final String RULES = "worth: { inputs: { amount: integer }, returns: boolean, result: amount > 0 }\n";
  private static final String WEAVE = """
      openapi: openapi.yaml
      rules: rules.yaml
      resources:
        /bills:
          state: status
          actions: { send: { from: draft, to: sent } }
          hooks: { usecase.beforeSend: worth }
          ruleBindings: { worth: { rule: worth, inputs: { amount: stored.amount }, refusal: { message: There is nothing to pay } } }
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
    Files.writeString(directory.resolve("rules.yaml"), RULES);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), WEAVE);
    server = Start.start(weave, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker());
    person = browser.new Person();
  }

  @AfterEach
  void stop() {
    person.leave();
    server.close();
  }

  private Browser.Tab.Thing thing(String name, String role) {
    return Browser.until(() -> tab.page().find(name, role), "there is no " + role + " '" + name + "'");
  }

  private void create(String customer, int amount) {
    tab = person.open("http://localhost:" + server.uri().getPort() + "/ui/#/bills/+");
    thing("Customer", "textbox").type(customer);
    thing("Amount", "spinbutton").type(String.valueOf(amount));
    thing("Save", "button").click();
    thing("Back to the list", "link").click();
    thing("Select " + customer, "checkbox");
  }

  private long sent() {
    return tab.page().all("cell").stream().filter(cell -> cell.text().equals("sent")).count();
  }

  @Test
  void theChosenItemsAreSentTogetherAndCannotBeChosenAgain() {
    create("Ada", 1);
    create("Ben", 2);
    create("Cleo", 3);
    assertNull(tab.page().find("Send (1)", "button"), "nothing is chosen yet");
    thing("Select Ada", "checkbox").click();
    thing("Send (1)", "button");
    thing("Select Cleo", "checkbox").click();
    thing("Send (2)", "button").click();
    Browser.until(() -> sent() == 2 ? true : null, "they are not sent");
    assertNull(tab.page().find("Select Ada", "checkbox"));
    thing("Select Ben", "checkbox");
  }

  @Test
  void aRefusalNamesTheItemAsTheListDoesAndChangesNothing() {
    create("Ada", 1);
    create("Nil", 0);
    thing("Select all", "checkbox").click();
    thing("Send (2)", "button").click();
    Browser.until(() -> tab.page().text().contains("Nil: There is nothing to pay") ? true : null, "nobody says why");
    assertEquals(0, sent());
  }

  @Test
  void moreItemsThanOneCallTakesCannotBeSent() {
    create("Ada", 1);
    create("Ben", 2);
    create("Cleo", 3);
    thing("Select all", "checkbox").click();
    Browser.Tab.Thing button = thing("Send (3 > 2)", "button");
    assertTrue(button.with("function () { return this.disabled; }").asBoolean());
  }
}
