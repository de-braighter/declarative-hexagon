package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import java.net.URI;

/** Runs the test skeleton against the shop. */
class ShopContractTest extends ShopSuite {
  private Server server;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Shop.start(0, weave(), database("contract"));
    return server.uri();
  }

  @Override
  void stop() {
    if (server != null) server.close();
  }
}
