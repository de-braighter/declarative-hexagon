package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;
import org.junit.jupiter.api.Nested;
import org.springframework.context.ConfigurableApplicationContext;

/** Runs the same test skeleton against the Spring applications that consist of readable, generated code. */
class SpringReadableTest {
  @Nested
  class Library extends LibrarySuite {
    private ConfigurableApplicationContext application;

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.readable(cloud.debraighter.spring.readable.library.LibraryApplication.class, cloud.debraighter.spring.readable.library.MessageBroker.class, broker);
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
      application = SpringApplications.readable(cloud.debraighter.spring.readable.desk.DeskApplication.class, cloud.debraighter.spring.readable.desk.MessageBroker.class, broker);
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }

  @Nested
  class Shop extends ContractSuite {
    private ConfigurableApplicationContext application;

    @Override
    Path weave() {
      return Path.of("../../example/shop/weave.yaml");
    }

    @Override
    URI start(InMemoryBroker broker) {
      application = SpringApplications.readable(cloud.debraighter.spring.readable.shop.ShopApplication.class, null, broker);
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
      application = SpringApplications.readable(cloud.debraighter.spring.readable.catalog.CatalogApplication.class, cloud.debraighter.spring.readable.catalog.MessageBroker.class, broker);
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
      application = SpringApplications.readable(cloud.debraighter.spring.readable.sales.SalesApplication.class, cloud.debraighter.spring.readable.sales.MessageBroker.class, broker);
      return SpringApplications.uri(application);
    }

    @Override
    void stop() {
      application.close();
    }
  }
}
