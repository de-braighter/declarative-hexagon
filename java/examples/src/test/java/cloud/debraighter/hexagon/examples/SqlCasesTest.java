package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.net.URI;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * The Java build must give the answers to the shared cases of the SQL store, also on a database that it made
 * itself before. With {@code -Dconformance.write=true} it writes them instead, for a person to review.
 */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class SqlCasesTest {
  static final SqlCases.Starter JAVA = (weave, address) -> {
    var server = Start.start(weave, 0, address, new InMemoryBroker());
    return new HttpCases.Started() {
      @Override
      public URI uri() {
        return server.uri();
      }

      @Override
      public void close() {
        server.close();
      }
    };
  };

  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersTheCases() throws IOException {
    return SqlCases.tests(JAVA, JAVA, Boolean.getBoolean("conformance.write"));
  }
}
