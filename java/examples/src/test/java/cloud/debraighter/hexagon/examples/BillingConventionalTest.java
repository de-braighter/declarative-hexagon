package cloud.debraighter.hexagon.examples;

import cloud.debraighter.conventional.masterdata.billing.BillingApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;

/** Runs the same test skeleton against the billing that was written the usual way. */
class BillingConventionalTest extends ContractSuite {
  private BillingApplication application;

  @Override
  Path weave() {
    return Path.of("../../example/masterdata/billing/weave.yaml");
  }

  @Override
  URI start(InMemoryBroker broker) throws Exception {
    application = new BillingApplication(0, "billing-conventional", broker);
    return application.uri();
  }

  @Override
  void stop() {
    application.close();
  }
}
