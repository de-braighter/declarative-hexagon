package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;

/**
 * The suite of the shop against the Node.js build: its actions, its states and its rule, on the shop without the
 * resources that need the shop's handwritten code, which the Node.js build cannot load yet.
 */
class ShopFlowNodeTest extends ShopSuite {
  private NodeProcess node;

  @Override
  Path weave() {
    return Path.of("../../conformance/suites/shop-flow/weave.yaml");
  }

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
