package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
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
import org.junit.jupiter.params.provider.ValueSource;

/** The page keeps the same promises as the service, in a real browser. */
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

  private static void run(Path scenarios, String example) throws IOException {
    List<Scenarios.Result> results = Scenarios.read(scenarios).run(
        EXAMPLES.resolve(example + "/weave.yaml"), name -> Library.code(Start.registry(name, new InMemoryBroker())), new PageVisit(browser));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }
}
