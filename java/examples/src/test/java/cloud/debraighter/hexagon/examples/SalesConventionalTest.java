package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.masterdata.sales.SalesApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;

/** Runs the same test skeleton against the sales system that was written the usual way. */
class SalesConventionalTest extends ContractSuite {
  private SalesApplication application;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/sales/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new SalesApplication(0, "sales-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
