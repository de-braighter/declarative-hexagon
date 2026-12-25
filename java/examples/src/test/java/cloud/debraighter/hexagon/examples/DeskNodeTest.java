package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;

/** The test skeleton against the desk, as the Node.js build serves it: actions, one of which sends a message. */
class DeskNodeTest extends DeskSuite {
  private NodeProcess node;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    node = NodeProcess.start(weave(), broker);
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
