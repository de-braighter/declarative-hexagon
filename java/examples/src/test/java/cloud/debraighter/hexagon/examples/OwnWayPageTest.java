package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

/** The page asks before an action, leaves a page out of the menu, and shows what is said only once. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class OwnWayPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Club, version: 1.0.0 }
      paths:
        /joins:
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Join" } } } }
            responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Join" } } } } }
        /notes:
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Note" } } } }
            responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Note" } } } } }
        /members:
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Member" } } } } } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Member" } } } }
            responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Member" } } } } }
        /members/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Member" } } } } } }
        /members/{id}/suspend:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          post: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Member" } } } } } }
      components:
        schemas:
          Join:
            type: object
            required: [id, word]
            properties: { id: { type: string, readOnly: true }, word: { type: string }, club: { type: string, readOnly: true } }
          Note:
            type: object
            required: [id, text]
            properties: { id: { type: string, readOnly: true }, text: { type: string } }
          Member:
            type: object
            required: [id, name]
            properties:
              id: { type: string, readOnly: true }
              name: { type: string }
              status: { type: string, enum: [active, suspended], default: active, readOnly: true }
              code: { type: string, readOnly: true }
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      ui: ui.yaml
      resources:
        /joins: { hooks: { usecase.afterCreate: greet } }
        /notes: {}
        /members:
          state: status
          actions: { suspend: { from: active, to: suspended } }
          hooks: { usecase.afterCreate: tell }
      """;
  private static final String UI = """
      pages:
        /joins: { menu: false }
        /members: { actions: { suspend: { confirm: "Suspend this member?" } } }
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
    Path weave = Files.writeString(directory.resolve("weave.yaml"), WEAVE);
    Registry registry = Start.registry("jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())
        .hook("tell", ObjectNode.class, ObjectNode.class, call -> call.output(call.output().deepCopy().put("code", "K7-42")))
        .hook("greet", ObjectNode.class, ObjectNode.class, call -> call.output(call.output().deepCopy().put("club", "Chess")));
    server = new Server(0, Weaver.application(weave, registry));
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

  private boolean shows(String text) {
    return tab.page().text().contains(text);
  }

  private void create(String field, String value) {
    thing(field, "textbox").type(value);
    thing("Save", "button").click();
  }

  @Test
  void aCodeThatIsToldOnceStaysUntilThePersonGoesOn() {
    visit("/members/+");
    create("Name", "Ada");
    Browser.Tab.Thing onwards = thing("Open", "link");
    assertTrue(shows("K7-42"));
    assertTrue(shows("This may not be shown again. Keep what you need."));
    assertTrue(!shows("active"), "what the item shows later need not stand here");
    onwards.click();
    thing("Suspend", "button");
    assertTrue(!shows("K7-42"));
  }

  @Test
  void anActionWithAQuestionRunsOnlyAfterTheAnswer() {
    visit("/members/+");
    create("Name", "Ada");
    thing("Open", "link").click();
    thing("Suspend", "button").click();
    thing("Suspend this member?", "dialog").find("Cancel", "button").click();
    Browser.until(() -> tab.page().find("Suspend this member?", "dialog") == null ? true : null, "the question stays");
    assertTrue(shows("active"));
    thing("Suspend", "button").click();
    thing("Suspend this member?", "dialog").find("Suspend", "button").click();
    Browser.until(() -> shows("suspended") ? true : null, "it is not suspended");
    assertNull(tab.page().find("Suspend", "button"));
  }

  @Test
  void aPageOutOfTheMenuKeepsItsAddress() {
    visit("");
    thing("New", "link"); // The first page of the menu, although the hidden one stands before it.
    List<String> menu = tab.page().all("link").stream().map(Browser.Tab.Thing::name).toList();
    assertEquals(List.of("Members", "Notes"), menu.stream().filter(List.of("Joins", "Notes", "Members")::contains).toList());
    visit("/joins");
    thing("Word", "textbox");
  }

  @Test
  void whatOnlyCreatesOpensItsFormAtOnceAndAgain() {
    visit("/notes");
    assertNotNull(thing("Text", "textbox"));
    assertNull(tab.page().find("Cancel", "link"));
    create("Text", "First");
    Browser.until(() -> tab.page().all("status").stream().anyMatch(one -> one.text().equals("Saved")) ? true : null, "it is not saved");
    Browser.until(() -> tab.page().find("Text", "textbox") instanceof Browser.Tab.Thing field
        && field.with("function () { return this.value; }").asText().isEmpty() ? true : null, "there is no new form");
  }

  @Test
  void anAnswerThatNobodyCanReadAgainIsShownWhole() {
    visit("/joins");
    create("Word", "Please");
    Browser.Tab.Thing back = thing("Back", "link");
    assertTrue(shows("Chess"));
    back.click();
    thing("Word", "textbox");
    assertTrue(!shows("Chess"));
  }
}
