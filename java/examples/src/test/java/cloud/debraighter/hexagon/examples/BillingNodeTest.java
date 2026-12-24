package cloud.debraighter.hexagon.examples;

import java.nio.file.Path;

/** The HTTP part of the test skeleton against the billing of the master data, as the Node.js build serves it. */
class BillingNodeTest extends NodeContractSuite {
  @Override
  Path weave() {
    return Path.of("../../example/masterdata/billing/weave.yaml");
  }
}
