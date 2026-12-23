package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.nio.file.Path;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Every declared example does the same on PostgreSQL. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = "jdbc:postgresql:.+")
class PostgresTest {
  @Nested
  class Library extends LibraryDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Desk extends DeskDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Catalog extends CatalogDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Sales extends SalesDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Billing extends BillingDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Warehouse extends WarehouseDeclarativeTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Shop extends ShopContractTest {
    @Override
    String database(String name) {
      return Postgres.schema();
    }
  }

  @Nested
  class Tasks extends TasksSuite {
    private Server server;

    @Override
    URI start(Path weave) throws Exception {
      server = new Server(0, Weaver.application(weave, Start.registry(Postgres.schema(), new InMemoryBroker()).with(meeting())));
      return server.uri();
    }

    @Override
    void stop() {
      server.close();
    }
  }

  @Nested
  class Expenses extends ExpensesTest {
    @Override
    String database() {
      return Postgres.schema();
    }
  }
}
