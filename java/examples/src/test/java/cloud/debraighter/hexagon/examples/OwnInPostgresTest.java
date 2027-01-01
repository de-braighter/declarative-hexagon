package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Items that only their owner sees are kept apart in PostgreSQL as they are in memory, in both builds. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class OwnInPostgresTest {
  private static final String CASES = "own-";

  @TestFactory
  Stream<DynamicTest> theJavaBuildAnswersAlike() throws IOException {
    return HttpCases.tests((weave, persons, mcp) -> {
      InventedPersons invented = InventedPersons.read(persons);
      Server server = Start.start(weave, 0, Postgres.schema(), new InMemoryBroker(), invented, List.of());
      return startedOf(server.uri(), invented.start(), server::close);
    }, false, CASES);
  }

  @TestFactory
  Stream<DynamicTest> theNodeBuildAnswersAlike() throws IOException {
    return HttpCases.tests((weave, persons, mcp) -> {
      NodeProcess node = NodeProcess.start(weave, null, Map.of("DATABASE_URL", Postgres.schema()),
          List.of("--persons", persons.toString()));
      return startedOf(node.uri(), node.start(), node::close);
    }, false, CASES);
  }

  /** Stops an application; the process of Node.js may be interrupted while it is waited for. */
  private interface Stop {
    void stop() throws Exception;
  }

  private static HttpCases.Started startedOf(URI uri, String start, Stop stop) {
    return new HttpCases.Started() {
      @Override
      public URI uri() {
        return uri;
      }

      @Override
      public String start() {
        return start;
      }

      @Override
      public void close() throws Exception {
        stop.stop();
      }
    };
  }
}
