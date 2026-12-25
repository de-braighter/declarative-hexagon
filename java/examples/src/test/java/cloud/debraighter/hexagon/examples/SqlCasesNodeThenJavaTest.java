package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The Node.js build must give the answers to the shared cases of the SQL store before the Java build on the same database. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class SqlCasesNodeThenJavaTest {
  @TestFactory
  Stream<DynamicContainer> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return Stream.of(DynamicContainer.dynamicContainer("node, then java", SqlCases.tests(SqlCasesNodeTest.NODE, SqlCasesTest.JAVA, false, true)));
  }
}
