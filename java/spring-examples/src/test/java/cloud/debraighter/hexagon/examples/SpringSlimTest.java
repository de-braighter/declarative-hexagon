package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;
import org.junit.jupiter.api.Nested;
import org.springframework.context.ConfigurableApplicationContext;

/** Runs the same test skeleton against the Spring applications that stand on the starter. */
class SpringSlimTest {
  /** The database of an application, in memory unless a test says otherwise. */
  String address() {
    return SpringApplications.memory();
  }

  @Nested
  class Library extends LibrarySuite {
    private ConfigurableApplicationContext application;

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.slim(cloud.debraighter.spring.slim.library.LibraryApplication.class, weave(), broker, address());
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }

  @Nested
  class Desk extends DeskSuite {
    private ConfigurableApplicationContext application;

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.slim(cloud.debraighter.spring.slim.desk.DeskApplication.class, weave(), broker, address());
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }

  @Nested
  class Shop extends ShopSuite {
    private ConfigurableApplicationContext application;

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.slim(cloud.debraighter.spring.slim.shop.ShopApplication.class, weave(), broker, address());
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }

  @Nested
  class Catalog extends ContractSuite {
    private ConfigurableApplicationContext application;

    @Override
    Path weave() {
      return Path.of("../../example/masterdata/catalog/weave.yaml");
    }

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.slim(cloud.debraighter.spring.slim.catalog.CatalogApplication.class, weave(), broker, address());
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }

  @Nested
  class Sales extends ContractSuite {
    private ConfigurableApplicationContext application;

    @Override
    Path weave() {
      return Path.of("../../example/masterdata/sales/weave.yaml");
    }

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.slim(cloud.debraighter.spring.slim.sales.SalesApplication.class, weave(), broker, address());
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }
}
