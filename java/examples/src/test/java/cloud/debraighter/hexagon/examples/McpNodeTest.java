package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;

/** The door of agents in the Node.js build, over HTTP, with the persons and the code that the Java build is given. */
class McpNodeTest extends McpSuite {
  private static final Path SUITE = Path.of("../../conformance/suites/mcp").toAbsolutePath().normalize();
  private static final Path LIBRARY_CODE = EXAMPLES.resolve("library/code.ts");

  private final List<NodeProcess> started = new ArrayList<>();

  @AfterEach
  void stop() throws InterruptedException {
    for (NodeProcess process : started) process.close();
    started.clear();
  }

  private NodeProcess start(Path weave, List<String> more) throws IOException {
    NodeProcess process = NodeProcess.start(weave, null, Map.of(), more);
    started.add(process);
    return process;
  }

  /** The arguments of an application with the door: the suite's persons and the code beside the weave file. */
  private static List<String> argumentsOf(Path weave, List<String> libraryParts, boolean door) {
    List<String> more = new ArrayList<>(List.of("--persons", SUITE.resolve("persons.yaml").toString()));
    if (door) more.add("--mcp");
    Path beside = weave.resolveSibling("code.ts");
    if (Files.exists(beside) && !libraryParts.contains("")) more.addAll(List.of("--code", beside.toString()));
    for (String part : libraryParts) more.addAll(List.of("--code", (part.isEmpty() ? "" : part + "=") + LIBRARY_CODE));
    return more;
  }

  private Mcp agentOf(NodeProcess process, String person) {
    McpWire wire = McpWire.over(process.uri(), process.start());
    return new Mcp(wire, person == null ? null : wire.bearer(person));
  }

  /** The shop is left out: the Node.js build cannot serve its query hook and its own parts yet, and says so at its start. */
  @Override
  List<String> schemaExamples() {
    return List.of("expenses", "tasks", "library", "desk", "orders");
  }

  @Override
  Mcp agent(Path weave, String person, List<String> libraryParts) throws IOException {
    return agentOf(start(weave, argumentsOf(weave, libraryParts, true)), person);
  }

  @Override
  Mcp broken(Path weave) throws IOException {
    List<String> more = new ArrayList<>(argumentsOf(weave, List.of(), true));
    more.addAll(List.of("--code", SUITE.resolve("code.ts").toString()));
    return agentOf(start(weave, more), null);
  }

  @Override
  String problem(Path weave) {
    return assertThrows(IOException.class, () -> agent(weave, null)).getMessage();
  }

  @Override
  McpWire withoutDoor(Path weave) throws IOException {
    NodeProcess process = start(weave, argumentsOf(weave, List.of(), false));
    return McpWire.over(process.uri(), process.start());
  }

  @Override
  String rawAnswer(Path weave, String request) throws IOException {
    NodeProcess process = start(weave, argumentsOf(weave, List.of(), true));
    try (Socket socket = new Socket(process.uri().getHost(), process.uri().getPort())) {
      socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
      return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
