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
  @ValueSource(strings = {"expenses", "tasks", "library"})
  void theExampleKeepsItsPromisesOnThePage(String example) throws IOException {
    run(EXAMPLES.resolve(example + "/scenarios.yaml"), example);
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

  private static void run(Path scenarios, String example) throws IOException {
    assertEquals(List.of(), results(scenarios, example).stream().filter(result -> result.failure() != null).toList());
  }

  private static List<Scenarios.Result> results(Path scenarios, String example) throws IOException {
    String folder = System.getenv("PAGE");
    Aspect page = folder == null ? UiPages.aspect() : UiPages.aspect(Path.of(folder));
    return Scenarios.read(scenarios).run(
        EXAMPLES.resolve(example + "/weave.yaml"), name -> Library.code(Start.registry(name, new InMemoryBroker())).with(page), new PageVisit(browser));
  }
}
