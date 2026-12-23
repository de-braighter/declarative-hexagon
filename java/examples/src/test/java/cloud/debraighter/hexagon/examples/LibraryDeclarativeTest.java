package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.library.Library;
import java.net.URI;

/** Runs the test skeleton against the declared library. */
class LibraryDeclarativeTest extends LibrarySuite {
  private Server server;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    server = Library.start(0, weave(), database("library-declarative"), broker);
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }
}
