package cloud.debraighter.hexagon.shop;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.QueryHook;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;

/** The example application. The handwritten code is the difference, and nothing else. */
public final class Shop {
  private Shop() {}

  public static void main(String[] args) throws IOException {
    Path weaveFile = Path.of(args.length > 0 ? args[0] : "../example/shop/weave.yaml");
    Server server = start(8080, weaveFile, "shop");
    System.out.println("Listening on " + server.uri());
  }

  public static Server start(int port, Path weaveFile, String database) throws IOException {
    var application = Weaver.application(weaveFile, registry(database));
    ShopBindings.check(application.resources());
    return new Server(port, application);
  }

  public static Registry registry(String database) {
    return Start.registry(database, new InMemoryBroker()).with(Shop::register);
  }

  public static void register(Registry registry) {
    registry
        .queryHook("priceLimit", Shop::priceLimit)
        .driven("fixedCurrencies", FixedCurrencies::new);
  }

  /** A query that the contract alone does not explain: maxPrice is not a property. */
  static void priceLimit(ObjectNode parameters, QueryHook.Conditions conditions) {
    JsonNode maxPrice = parameters.remove("maxPrice");
    if (maxPrice != null) conditions.add("\"price\" <= ?", maxPrice.decimalValue());
  }
}
