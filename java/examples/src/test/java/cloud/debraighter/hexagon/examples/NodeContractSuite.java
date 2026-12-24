package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;

/**
 * Runs the HTTP part of the test skeleton against the Node.js build, started as a process with the weave file.
 * The events join once that build has a broker (slice S5 of DH-Node), so it gets none here.
 */
abstract class NodeContractSuite extends HttpContractSuite {
  private NodeProcess node;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    node = NodeProcess.start(weave());
    return node.uri();
  }

  @Override
  void stop() {
    try {
      node.close();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
