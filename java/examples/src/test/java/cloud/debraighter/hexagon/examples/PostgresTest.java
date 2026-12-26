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
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
    }
  }

  @Nested
  class Desk extends DeskDeclarativeTest {
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
    }
  }

  @Nested
  class Catalog extends CatalogDeclarativeTest {
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
    }
  }

  @Nested
  class Sales extends SalesDeclarativeTest {
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
    }
  }

  @Nested
  class Billing extends BillingDeclarativeTest {
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
    }
  }

  @Nested
  class Warehouse extends WarehouseDeclarativeTest {
    private final String address = Postgres.schema();

    @Override
    String database(String name) {
      return address;
    }

    @Override
    int refused() {
      return Postgres.setAside(address);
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
