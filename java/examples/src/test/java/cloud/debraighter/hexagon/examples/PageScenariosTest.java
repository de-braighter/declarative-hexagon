package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The page keeps the same promises as the service, in a real browser. The variable PAGE may hold the folder
 * of another page, and then the same is asked of that one.
 */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class PageScenariosTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath();
  private static Browser browser;

  @BeforeAll
  static void open() throws IOException {
    browser = new Browser();
  }

  @AfterAll
  static void close() throws IOException {
    browser.close();
  }

  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "library", "orders"})
  void theExampleKeepsItsPromisesOnThePage(String example) throws IOException {
    run(EXAMPLES.resolve(example + "/scenarios.yaml"), example);
  }

  /** A part has the page of the whole application, also where its paths have a place before them. */
  @ParameterizedTest
  @ValueSource(strings = {"", "/office"})
  void aPartKeepsItsPromisesOnThePage(String at) throws IOException {
    Path expenses = EXAMPLES.resolve("expenses");
    Aspect page = page();
    List<Scenarios.Result> results = Scenarios.read(Wrapped.scenarios(expenses, at)).runParts(
        Wrapped.file(expenses.resolve("weave.yaml"), at), name -> part -> part.isEmpty()
            ? Start.part(name, new InMemoryBroker()).with(page) : Start.part(name + part, new InMemoryBroker()),
        new PageVisit(browser));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  /** Two people have the same task open. */
  @Test
  void whoSeesSomethingOutOfDateIsOfferedTheLatestState(@TempDir Path directory) throws IOException {
    Files.copy(EXAMPLES.resolve("expenses/persons.yaml"), directory.resolve("persons.yaml"));
    run(Files.writeString(directory.resolve("scenarios.yaml"), """
        persons: persons.yaml
        scenarios:
          Lea does not finish what Sam has changed:
            - { as: Sam, do: create, at: /tasks, with: { title: First }, name: task }
            - { as: Lea, do: read, item: task }
            - { as: Sam, do: update, item: task, with: { title: Second } }
            - { as: Lea, do: finish, item: task, refused: 412 }
            - { as: Lea, do: update, item: task, with: { title: Third }, refused: 412 }
            - { as: Lea, do: read, item: task, then: { title: Second } }
            - { as: Lea, do: finish, item: task }
            - { as: Sam, do: delete, item: task, refused: 412 }
        """), "tasks");
  }

  /** Nothing is offered for an item that is gone, and that says nothing about the person or the state. */
  @ParameterizedTest
  @CsvSource({"403, '{ as: Lea, do: list, at: /expenses }'", "409, '{ as: Lea, do: list, at: /expenses }'", "409, '{ as: Lea, do: read, item: bus }'"})
  void anItemThatIsGoneIsNoOtherRefusal(int refused, String before, @TempDir Path directory) throws IOException {
    Files.copy(EXAMPLES.resolve("expenses/persons.yaml"), directory.resolve("persons.yaml"));
    Path scenarios = Files.writeString(directory.resolve("scenarios.yaml"), """
        persons: persons.yaml
        scenarios:
          gone:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1 }, name: train }
            - { as: Lea, do: approve, item: train }
            - { as: Sam, do: list, at: /expenses }
            - { as: Sam, do: create, at: /expenses, with: { title: Bus, amount: 1 }, name: bus }
            - BEFORE
            - { as: Sam, do: delete, item: bus }
            - { as: Lea, do: approve, item: bus, refused: REFUSED }
        """.replace("REFUSED", "" + refused).replace("BEFORE", before));
    String failure = results(scenarios, "expenses").getFirst().failure();
    assertTrue(failure != null && failure.startsWith("step 7"), failure);
  }

  /** The page only leaves something out, so the driver has to find out why. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "{ as: Sam, do: approve, item: train, refused: 409 }",
      "{ as: Lea, do: approve, item: hotel, refused: 403 }",
      "{ as: Lea, do: create, at: /expenses, with: { title: Car, amount: 1 }, refused: 401 }",
      "{ as: Guest, do: list, at: /expenses, refused: 404 }"})
  void whatIsNotOfferedHasTheRightReason(String step, @TempDir Path directory) throws IOException {
    Files.copy(EXAMPLES.resolve("expenses/persons.yaml"), directory.resolve("persons.yaml"));
    String failure = results(Files.writeString(directory.resolve("scenarios.yaml"), """
        persons: persons.yaml
        scenarios:
          reason:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1 }, name: train }
            - { as: Sam, do: create, at: /expenses, with: { title: Hotel, amount: 1 }, name: hotel }
            - { as: Lea, do: approve, item: hotel }
            - { as: Lea, do: list, at: /expenses }
            - STEP
          others:
            - { as: Sam, do: create, at: /expenses, with: { title: Bus, amount: 1 }, name: bus }
            - { as: Lea, do: approve, item: bus }
        """.replace("STEP", step)), "expenses").getFirst().failure();
    assertTrue(failure != null && failure.startsWith("step 5"), failure);
  }

  /** The service judges the input before the state, so the driver has to ask with the input that a person would send. */
  @Test
  void anActionThatNeedsAFormIsAskedWithOne(@TempDir Path directory) throws IOException {
    for (String file : List.of("persons.yaml", "weave.yaml")) Files.copy(EXAMPLES.resolve("expenses/" + file), directory.resolve(file));
    String contract = Files.readString(EXAMPLES.resolve("expenses/openapi.yaml"));
    String asked = contract.replaceFirst("(  /expenses/\\{id}/approve:\n    parameters: .*\n    post:\n)",
        "$1      requestBody: { required: true, content: { application/json: { schema: { type: object, properties: { note: { type: string } } } } } }\n");
    assertTrue(!asked.equals(contract), contract);
    Files.writeString(directory.resolve("openapi.yaml"), asked.replaceFirst("        title: \\{ type: string, minLength: 1, maxLength: 200 }\n",
        "$0        note: { type: string, readOnly: true }\n"));
    Path weave = directory.resolve("weave.yaml");
    Files.writeString(weave, Files.readString(weave).replace("to: approved }", "to: approved, set: { note: note } }"));
    Path scenarios = Files.writeString(directory.resolve("scenarios.yaml"), """
        persons: persons.yaml
        scenarios:
          once is enough:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1 }, name: train }
            - { as: Lea, do: approve, item: train, with: { note: Yes } }
            - { as: Lea, do: approve, item: train, refused: 409 }
            - { as: Lea, do: approve, item: train, with: { note: null }, refused: 409 }
          not offered is no wrong input:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1 }, name: train }
            - { as: Lea, do: approve, item: train }
            - { as: Lea, do: approve, item: train, refused: 400 }
        """);
    List<Scenarios.Result> results = Scenarios.read(scenarios).run(
        weave, name -> Start.registry(name, new InMemoryBroker()), new PageVisit(browser));
    assertEquals(null, results.getFirst().failure());
    assertTrue(results.getLast().failure() != null && results.getLast().failure().startsWith("step 3"), results.getLast().failure());
  }

  /** What cannot be chosen is wrong at its own field and at no other. */
  @Test
  void aChoiceThatIsNotOfferedBelongsToItsField(@TempDir Path directory) throws IOException {
    for (String file : List.of("persons.yaml", "weave.yaml")) Files.copy(EXAMPLES.resolve("expenses/" + file), directory.resolve(file));
    String contract = Files.readString(EXAMPLES.resolve("expenses/openapi.yaml"));
    assertTrue(contract.contains("        title: { type: string, minLength: 1, maxLength: 200 }\n"));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replaceFirst("        title: \\{ type: string, minLength: 1, maxLength: 200 }\n",
        "$0        size: { type: string, enum: [small, big] }\n"));
    Path scenarios = Files.writeString(directory.resolve("scenarios.yaml"), """
        persons: persons.yaml
        scenarios:
          right:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1, size: huge }, refused: { status: 400, property: size } }
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 0, size: huge }, refused: { status: 400, property: amount } }
          wrong:
            - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1, size: huge }, refused: { status: 400, property: title } }
        """);
    List<Scenarios.Result> results = Scenarios.read(scenarios).run(
        directory.resolve("weave.yaml"), name -> Start.registry(name, new InMemoryBroker()), new PageVisit(browser));
    assertEquals(null, results.getFirst().failure());
    assertTrue(results.getLast().failure() != null, "the refusal is about another field");
  }

  private static Aspect page() throws IOException {
    String folder = System.getenv("PAGE");
    return folder == null ? UiPages.aspect() : UiPages.aspect(Path.of(folder));
  }

  private static void run(Path scenarios, String example) throws IOException {
    assertEquals(List.of(), results(scenarios, example).stream().filter(result -> result.failure() != null).toList());
  }

  private static List<Scenarios.Result> results(Path scenarios, String example) throws IOException {
    Aspect page = page();
    return Scenarios.read(scenarios).run(
        EXAMPLES.resolve(example + "/weave.yaml"), name -> Library.code(Start.registry(name, new InMemoryBroker())).with(page), new PageVisit(browser));
  }
}
