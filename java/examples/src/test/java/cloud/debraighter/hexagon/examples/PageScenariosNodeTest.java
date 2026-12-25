package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The page that the Node.js build serves keeps the same promises as the one of the Java build, in a real browser:
 * the scenarios of every example run on it unchanged. The variable PAGE may hold the folder of another page.
 */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class PageScenariosNodeTest {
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

  /** Orders is left out: the Node.js build cannot serve its lists of lines yet, and says so at its start. */
  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "library"})
  void theExampleKeepsItsPromisesOnTheNodePage(String example) throws IOException {
    Path folder = EXAMPLES.resolve(example);
    List<Scenarios.Result> results = Scenarios.read(folder.resolve("scenarios.yaml")).run(folder.resolve("weave.yaml"),
        name -> Library.code(Start.registry(name, new InMemoryBroker())), new PageVisit(browser, node(folder, folder.resolve("weave.yaml"))));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  /** A part has the page of the whole application, also where its paths have a place before them. */
  @ParameterizedTest
  @ValueSource(strings = {"", "/office"})
  void aPartKeepsItsPromisesOnTheNodePage(String at) throws IOException {
    Path folder = EXAMPLES.resolve("expenses");
    Path weave = Wrapped.file(folder.resolve("weave.yaml"), at);
    List<Scenarios.Result> results = Scenarios.read(Wrapped.scenarios(folder, at)).runParts(
        weave, name -> Start.registries(name, new InMemoryBroker()), new PageVisit(browser, node(folder, weave)));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  /** The Java build names the steps and the items; the Node.js build serves each scenario from a start of its own. */
  private static PageVisit.Host node(Path folder, Path weave) {
    List<String> more = new ArrayList<>();
    if (Files.exists(folder.resolve("persons.yaml"))) more.addAll(List.of("--persons", folder.resolve("persons.yaml").toString()));
    if (Files.exists(folder.resolve("code.ts"))) more.addAll(List.of("--code", folder.resolve("code.ts").toString()));
    String page = System.getenv("PAGE");
    if (page != null) more.addAll(List.of("--page", page));
    return (application, persons) -> {
      NodeProcess process = NodeProcess.start(weave, null, Map.of(), more);
      return new PageVisit.Hosted("http://localhost:" + process.uri().getPort(), process.start(), process);
    };
  }
}
