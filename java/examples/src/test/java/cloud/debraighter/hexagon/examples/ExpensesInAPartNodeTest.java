package cloud.debraighter.hexagon.examples;

import java.net.URI;
import java.nio.file.Path;

/** The same suite against the Node.js build with the expenses as a part: a wrapper changes nothing for a person. */
class ExpensesInAPartNodeTest extends ExpensesNodeTest {
  @Override
  URI start(Path weave) throws Exception {
    return super.start(Wrapped.file(weave, ""));
  }

  @Override
  String code(Path module) {
    return Wrapped.PART + "=" + module;
  }
}
