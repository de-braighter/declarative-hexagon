package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The launcher starts the Node.js build and stops it. What the build serves, the suites judge. */
class NodeProcessTest {
  @Test
  void startsTheNodeBuildAndStopsIt() throws Exception {
    NodeProcess node = NodeProcess.start(Path.of("../../example/masterdata/catalog/weave.yaml"));
    try {
      Http.Answer answer = new Http(node.uri()).send("GET", "unknown", "");
      assertEquals(404, answer.status());
      assertEquals("application/problem+json", answer.headers().firstValue("Content-Type").orElse(""));
    } finally {
      node.close();
    }
    assertFalse(node.isAlive());
  }
}
