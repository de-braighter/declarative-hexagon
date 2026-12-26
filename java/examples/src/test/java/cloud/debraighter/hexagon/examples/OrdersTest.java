package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** The orders in the Java build, in a file and on PostgreSQL. */
class OrdersTest extends OrdersSuite {
  @TempDir Path directory;

  /** ScenariosTest runs them in memory, McpTest as an agent and PageScenariosTest in a browser. */
  @Test
  @EnabledIfEnvironmentVariable(named = "POSTGRES_URL", matches = ".+")
  void theScenariosHoldOnPostgres() throws Exception {
    List<Scenarios.Result> results = Scenarios.read(ORDERS.resolve("scenarios.yaml"))
        .run(ORDERS.resolve("weave.yaml"), name -> Start.registry(Postgres.schema(), new InMemoryBroker()));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  @Override
  Started start(String kind) throws Exception {
    String address = kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
    InventedPersons persons = InventedPersons.read(ORDERS.resolve("persons.yaml"));
    Server server = Start.start(ORDERS.resolve("weave.yaml"), 0, address, new InMemoryBroker(), persons);
    return new Started() {
      @Override
      public URI uri() {
        return server.uri();
      }

      @Override
      public String start() {
        return persons.start();
      }

      @Override
      public void close() {
        server.close();
      }
    };
  }
}
