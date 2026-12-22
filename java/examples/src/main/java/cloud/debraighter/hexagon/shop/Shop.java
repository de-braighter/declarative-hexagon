package cloud.debraighter.hexagon.shop;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Problem;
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
    var woven = Weaver.weave(weaveFile, registry(database));
    ShopBindings.check(woven);
    return new Server(port, woven);
  }

  public static Registry registry(String database) {
    return Start.registry(database, new InMemoryBroker()).with(Shop::register);
  }

  public static void register(Registry registry) {
    registry
        .hook("limitDuration", ObjectNode.class, ObjectNode.class, Shop::limitDuration)
        .queryHook("priceLimit", Shop::priceLimit)
        .driven("fixedCurrencies", FixedCurrencies::new);
  }

  /** The business rule of this application. Its types fit creating and updating an item. */
  static void limitDuration(Call<ObjectNode, ObjectNode> call) {
    if (call.input().path("months").asLong() > 60) {
      throw Problem.ruleViolated("A contract runs for at most 60 months");
    }
  }

  /** A query that the contract alone does not explain: maxPrice is not a property. */
  static void priceLimit(ObjectNode parameters, QueryHook.Conditions conditions) {
    JsonNode maxPrice = parameters.remove("maxPrice");
    if (maxPrice != null) conditions.add("\"price\" <= ?", maxPrice.decimalValue());
  }
}
