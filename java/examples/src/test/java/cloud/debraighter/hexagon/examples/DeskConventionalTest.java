package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.desk.DeskApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;

/** Runs the same test skeleton against the desk that was written the usual way. */
class DeskConventionalTest extends DeskSuite {
  private DeskApplication application;

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new DeskApplication(0, "desk-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
