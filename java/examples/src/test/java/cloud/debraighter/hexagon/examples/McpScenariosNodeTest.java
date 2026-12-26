package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The door of agents of the Node.js build keeps the promises of every example, as McpTest shows them for Java: the
 * scenarios run unchanged by the tools. The Java build names the steps; each scenario starts a Node.js build of its own.
 */
class McpScenariosNodeTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();

  /** Orders is left out: the Node.js build cannot serve its hooks yet, and says so at its start. */
  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "library"})
  void theExampleKeepsItsPromisesToAnAgentOfNode(String example) throws IOException {
    Path folder = EXAMPLES.resolve(example);
    List<Scenarios.Result> results = Scenarios.read(folder.resolve("scenarios.yaml")).run(folder.resolve("weave.yaml"),
        name -> Library.code(Start.registry(name, new InMemoryBroker())).with(McpDoor.aspect()), new ToolVisit(node(folder, folder.resolve("weave.yaml"))));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/office"})
  void aPartKeepsItsPromisesToAnAgentOfNode(String at) throws IOException {
    Path folder = EXAMPLES.resolve("expenses");
    Path weave = Wrapped.file(folder.resolve("weave.yaml"), at);
    List<Scenarios.Result> results = Scenarios.read(Wrapped.scenarios(folder, at)).runParts(weave, name -> {
      var plain = Start.registries(name, new InMemoryBroker());
      return part -> part.isEmpty() ? plain.apply(part).with(McpDoor.aspect()) : plain.apply(part);
    }, new ToolVisit(node(folder, weave)));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  private static ToolVisit.Host node(Path folder, Path weave) {
    List<String> more = new ArrayList<>(List.of("--mcp"));
    if (Files.exists(folder.resolve("persons.yaml"))) more.addAll(List.of("--persons", folder.resolve("persons.yaml").toString()));
    if (Files.exists(folder.resolve("code.ts"))) more.addAll(List.of("--code", folder.resolve("code.ts").toString()));
    return (application, persons) -> {
      NodeProcess process = NodeProcess.start(weave, null, Map.of(), more);
      return new ToolVisit.Hosted(McpWire.over(process.uri(), process.start()), process);
    };
  }
}
