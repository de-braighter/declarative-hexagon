package cloud.debraighter.hexagon.examples;

import java.nio.file.Path;

/** The test skeleton against the warehouse of the master data, as the Node.js build serves it. */
class WarehouseNodeTest extends NodeContractSuite {
  @Override
  Path weave() {
    return Path.of("../../example/masterdata/warehouse/weave.yaml");
  }
}
