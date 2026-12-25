package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The parts of an application against the Node.js build, each part named with its code on the command line. */
class PartsNodeTest extends PartsSuite {
  private static final Path CODE = Path.of("../../example/library/code.ts");

  @Override
  Running start(Path weave, List<String> libraryParts) throws Exception {
    NodeProcess node = NodeProcess.start(weave, null, Map.of(), codeOf(libraryParts));
    return new Running() {
      @Override
      public URI uri() {
        return node.uri();
      }

      @Override
      public void close() throws InterruptedException {
        if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the test");
        node.close();
      }
    };
  }

  @Override
  String problem(Path weave) {
    return assertThrows(Exception.class, () -> start(weave, List.of("library")).close()).getMessage();
  }

  @Override
  String problemWithoutCode(Path weave) {
    return assertThrows(Exception.class, () -> start(weave, List.of()).close()).getMessage();
  }

  private static List<String> codeOf(List<String> libraryParts) {
    List<String> arguments = new ArrayList<>();
    for (String part : libraryParts) {
      arguments.add("--code");
      arguments.add(part + "=" + CODE);
    }
    return arguments;
  }
}
