package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;

/** Runs the test skeleton against the declared desk. */
class DeskDeclarativeTest extends DeskSuite {
  private Server server;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Start.start(weave(), 0, database("desk-declarative"), broker);
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }
}
