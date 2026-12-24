package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;

/**
 * Runs the test skeleton against the Node.js build, started as a process with the weave file, which joins the
 * suite's broker over its standard input and output.
 */
abstract class NodeContractSuite extends ContractSuite {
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
