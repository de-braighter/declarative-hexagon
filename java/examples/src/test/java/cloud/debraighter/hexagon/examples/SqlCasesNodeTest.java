package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The Node.js build must give the answers to the shared cases of the SQL store: alone, after the Java build on the
 * same database, and before it.
 */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class SqlCasesNodeTest {
  static final SqlCases.Starter NODE = (weave, address) -> {
    NodeProcess node = NodeProcess.start(weave, null, Map.of("DATABASE_URL", address));
    return new HttpCases.Started() {
      @Override
      public URI uri() {
        return node.uri();
      }

      @Override
      public void close() throws InterruptedException {
        if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the case");
        node.close();
      }
    };
  };

  @TestFactory
  Stream<DynamicContainer> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return Stream.of(
        DynamicContainer.dynamicContainer("node, then node", SqlCases.tests(NODE, NODE, false, true)),
        DynamicContainer.dynamicContainer("java, then node", SqlCases.tests(SqlCasesTest.JAVA, NODE, false, true)),
        DynamicContainer.dynamicContainer("node, then java", SqlCases.tests(NODE, SqlCasesTest.JAVA, false, true)));
  }
}
