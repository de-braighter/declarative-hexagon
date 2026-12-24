package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.conventional.masterdata.billing.BillingApplication;
import cloud.debraighter.conventional.masterdata.catalog.CatalogApplication;
import cloud.debraighter.conventional.masterdata.sales.SalesApplication;
import cloud.debraighter.conventional.masterdata.warehouse.WarehouseApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Master data, kept in the catalog and passed on to three systems that each keep a copy. Every system exists
 * declared, written the usual way, and served by the Node.js build, and the builds can be mixed.
 */
class MasterDataTest {
  private static final List<String> COPIES = List.of("sales", "warehouse", "billing");

  /** One running system: where it answers, and how it stops. */
  private record Running(URI uri, AutoCloseable stop) {}

  @ParameterizedTest(name = "catalog {0}, receivers {1}")
  @CsvSource({"declared,declared", "usual,usual", "declared,usual", "usual,declared",
      "node,node", "declared,node", "node,declared", "node,usual", "usual,node"})
  void aChangeInTheCatalogReachesEverySystem(String catalogBuild, String receiverBuild) throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    String name = catalogBuild + "-" + receiverBuild;
    List<Running> running = new ArrayList<>();
    try {
      running.add(start(catalogBuild, "catalog", name, broker));
      for (String copy : COPIES) running.add(start(receiverBuild, copy, name, broker));
      Http catalog = new Http(running.getFirst().uri());
      List<Http> copies = running.subList(1, running.size()).stream().map(system -> new Http(system.uri())).toList();

      JsonNode lamp = catalog.send("POST", "/products", "{\"name\":\"Lamp\",\"sku\":\"L-100\"}").body();
      String id = lamp.path("id").asText();
      for (Http copy : copies) assertEquals(lamp, copy.send("GET", "/products/" + id, "").body());

      JsonNode chair = catalog.send("PUT", "/products/" + id, "{\"name\":\"Chair\"}").body();
      for (Http copy : copies) assertEquals(chair, copy.send("GET", "/products/" + id, "").body());

      assertEquals(204, catalog.send("DELETE", "/products/" + id, "").status());
      for (Http copy : copies) assertEquals(404, copy.send("GET", "/products/" + id, "").status());
    } finally {
      stopAll(running);
    }
  }

  /** Stops every system, also after one fails to stop, so that no process is left behind; then names the first failure. */
  private static void stopAll(List<Running> running) throws Exception {
    Exception first = null;
    for (Running system : running) {
      try {
        system.stop().close();
      } catch (Exception failure) {
        if (first == null) first = failure;
      }
    }
    if (first != null) throw first;
  }

  private static Running start(String build, String system, String name, InMemoryBroker broker) throws Exception {
    Path weave = Path.of("../../example/masterdata/" + system + "/weave.yaml");
    String database = system + "-" + name;
    return switch (build) {
      case "declared" -> {
        var server = Start.start(weave, 0, database, broker);
        yield new Running(server.uri(), server::close);
      }
      case "node" -> {
        var node = NodeProcess.start(weave, broker);
        yield new Running(node.uri(), node::close);
      }
      default -> usual(system, database, broker);
    };
  }

  private static Running usual(String system, String database, InMemoryBroker broker) throws Exception {
    return switch (system) {
      case "catalog" -> {
        var application = new CatalogApplication(0, database, broker);
        yield new Running(application.uri(), application);
      }
      case "sales" -> {
        var application = new SalesApplication(0, database, broker);
        yield new Running(application.uri(), application);
      }
      case "warehouse" -> {
        var application = new WarehouseApplication(0, database, broker);
        yield new Running(application.uri(), application);
      }
      default -> {
        var application = new BillingApplication(0, database, broker);
        yield new Running(application.uri(), application);
      }
    };
  }
}
