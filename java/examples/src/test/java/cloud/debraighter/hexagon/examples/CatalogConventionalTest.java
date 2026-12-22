package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.masterdata.catalog.CatalogApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;

/** Runs the same test skeleton against the catalog that was written the usual way. */
class CatalogConventionalTest extends ContractSuite {
  private CatalogApplication application;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/catalog/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new CatalogApplication(0, "catalog-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
