package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;

/** Runs the test skeleton against the declared sales system. */
class SalesDeclarativeTest extends ContractSuite {
  private Server server;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/sales/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Start.start(weave(), 0, database("sales-declarative"), broker);
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }
}
