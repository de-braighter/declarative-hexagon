package cloud.debraighter.hexagon.examples;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Two parts under one sign-in against the Node.js build. */
class SharedSignInNodeTest extends SharedSignInSuite {
  @Override
  Running start(Path weave) throws Exception {
    NodeProcess node = NodeProcess.start(weave, null, Map.of(), List.of("--persons", PERSONS.toString()));
    return new Running() {
      @Override
      public URI uri() {
        return node.uri();
      }

      @Override
      public String signIn() {
        return node.start();
      }

      @Override
      public void close() throws InterruptedException {
        if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the test");
        node.close();
      }
    };
  }
}
