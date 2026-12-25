package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The Node.js build, started as a process, must give the answers to the shared cases of REST that Java gives. */
class HttpCasesNodeTest {
  @TestFactory
  Stream<DynamicTest> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return HttpCases.tests((weave, persons, mcp) -> {
      List<String> more = new ArrayList<>(persons == null ? List.of() : List.of("--persons", persons.toString()));
      if (mcp) more.add("--mcp");
      NodeProcess node = NodeProcess.start(weave, null, Map.of(), more);
      return new HttpCases.Started() {
        @Override
        public URI uri() {
          return node.uri();
        }

        @Override
        public String start() {
          return node.start();
        }

        @Override
        public void close() throws InterruptedException {
          node.close();
        }
      };
    }, false);
  }
}
