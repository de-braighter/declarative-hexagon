package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;

/** The tests of the desk. All of them come from the contracts. */
abstract class DeskSuite extends ContractSuite {
  @Override
  Path weave() {
    return Path.of("../../example/desk/weave.yaml");
  }

  /** The library announces a loan that is active by then. */
  @Override
  ObjectNode messageFor(String channel, ObjectNode item) {
    return item.put("status", "active");
  }
}
