package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import java.net.URI;
import java.nio.file.Path;

/** Runs the test skeleton against the shop. */
class ShopContractTest extends ContractSuite {
  private Server server;

  @Override
  Path weave() {
    return Path.of("../../example/shop/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Shop.start(0, weave(), "contract");
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }
}
