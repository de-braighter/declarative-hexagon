package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The Node.js build must give the answers to the shared cases of the SQL store after the Java build on the same database. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class SqlCasesJavaThenNodeTest {
  @TestFactory
  Stream<DynamicContainer> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return Stream.of(DynamicContainer.dynamicContainer("java, then node", SqlCases.tests(SqlCasesTest.JAVA, SqlCasesNodeTest.NODE, false, true)));
  }
}
