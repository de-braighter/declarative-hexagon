package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** The suite of the library against the Node.js build, with the library's code of example/library/code.ts. */
class LibraryNodeTest extends LibrarySuite {
  private static final Path CODE = Path.of("../../example/library/code.ts");

  private NodeProcess node;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    node = NodeProcess.start(weave(), broker, Map.of(), List.of("--code", CODE.toString()));
    return node.uri();
  }

  @Override
  void stop() {
    try {
      if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the suite");
      node.close();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
