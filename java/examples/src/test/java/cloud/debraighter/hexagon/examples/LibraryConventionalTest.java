package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.library.LibraryApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;

/** Runs the same test skeleton against the library that was written the usual way. */
class LibraryConventionalTest extends LibrarySuite {
  private LibraryApplication application;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new LibraryApplication(0, "library-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
