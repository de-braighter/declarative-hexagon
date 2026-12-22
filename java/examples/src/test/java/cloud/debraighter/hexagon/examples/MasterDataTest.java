package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.conventional.masterdata.billing.BillingApplication;
import cloud.debraighter.conventional.masterdata.catalog.CatalogApplication;
import cloud.debraighter.conventional.masterdata.sales.SalesApplication;
import cloud.debraighter.conventional.masterdata.warehouse.WarehouseApplication;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Master data, kept in the catalog and passed on to three systems that each keep a copy. Every
 * system exists declared and written the usual way, and the builds can be mixed.
 */
class MasterDataTest {
  @ParameterizedTest(name = "catalog {0}, receivers {1}")
  @CsvSource({"declared,declared", "usual,usual", "declared,usual", "usual,declared"})
  void aChangeInTheCatalogReachesEverySystem(String catalogBuild, String receiverBuild) throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    String name = catalogBuild + "-" + receiverBuild;
    boolean declared = receiverBuild.equals("declared");
    try (var owner = catalogBuild.equals("declared")
            ? Start.start(Path.of("../../example/masterdata/catalog/weave.yaml"), 0, "catalog-" + name, broker) : null;
        var usualOwner = owner == null ? new CatalogApplication(0, "catalog-" + name, broker) : null;
        var sales = declared ? Start.start(Path.of("../../example/masterdata/sales/weave.yaml"), 0, "sales-" + name, broker) : null;
        var warehouse = declared
            ? Start.start(Path.of("../../example/masterdata/warehouse/weave.yaml"), 0, "warehouse-" + name, broker) : null;
        var billing = declared
            ? Start.start(Path.of("../../example/masterdata/billing/weave.yaml"), 0, "billing-" + name, broker) : null;
        var usualSales = declared ? null : new SalesApplication(0, "sales-" + name, broker);
        var usualWarehouse = declared ? null : new WarehouseApplication(0, "warehouse-" + name, broker);
        var usualBilling = declared ? null : new BillingApplication(0, "billing-" + name, broker)) {
      Http catalog = new Http(owner != null ? owner.uri() : usualOwner.uri());
      List<Http> copies = declared
          ? List.of(new Http(sales.uri()), new Http(warehouse.uri()), new Http(billing.uri()))
          : List.of(new Http(usualSales.uri()), new Http(usualWarehouse.uri()), new Http(usualBilling.uri()));

      JsonNode lamp = catalog.send("POST", "/products", "{\"name\":\"Lamp\",\"sku\":\"L-100\"}").body();
      String id = lamp.path("id").asText();
      for (Http copy : copies) assertEquals(lamp, copy.send("GET", "/products/" + id, "").body());

      JsonNode chair = catalog.send("PUT", "/products/" + id, "{\"name\":\"Chair\"}").body();
      for (Http copy : copies) assertEquals(chair, copy.send("GET", "/products/" + id, "").body());

      assertEquals(204, catalog.send("DELETE", "/products/" + id, "").status());
      for (Http copy : copies) assertEquals(404, copy.send("GET", "/products/" + id, "").status());
    }
  }
}
