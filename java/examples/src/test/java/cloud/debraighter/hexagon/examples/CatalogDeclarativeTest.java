package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;

/** Runs the test skeleton against the declared catalog. */
class CatalogDeclarativeTest extends ContractSuite {
  private Server server;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/catalog/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Start.start(weave(), 0, database("catalog-declarative"), broker);
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }
}
