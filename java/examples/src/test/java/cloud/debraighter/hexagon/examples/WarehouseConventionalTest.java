package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.masterdata.warehouse.WarehouseApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;

/** Runs the same test skeleton against the warehouse that was written the usual way. */
class WarehouseConventionalTest extends ContractSuite {
  private WarehouseApplication application;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/warehouse/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new WarehouseApplication(0, "warehouse-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
