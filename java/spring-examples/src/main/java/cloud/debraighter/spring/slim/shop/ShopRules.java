package cloud.debraighter.spring.slim.shop;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.QueryHook;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.springframework.stereotype.Component;

/** Everything that is different about the shop: a rule, a query and a replaced part. */
@Component
class ShopRules implements Aspect {
  @Override
  public void register(Registry registry) {
    registry
        .hook("limitDuration", ObjectNode.class, ObjectNode.class, ShopRules::limitDuration)
        .queryHook("priceLimit", ShopRules::priceLimit)
        .driven("fixedCurrencies", FixedCurrencies::new);
  }

  private static void limitDuration(Call<ObjectNode, ObjectNode> call) {
    if (call.input().path("months").asLong() > 60) {
      throw Problem.ruleViolated("A contract runs for at most 60 months");
    }
  }

  private static void priceLimit(ObjectNode parameters, QueryHook.Conditions conditions) {
    JsonNode maxPrice = parameters.remove("maxPrice");
    if (maxPrice != null) conditions.add("\"price\" <= ?", maxPrice.decimalValue());
  }

  private static final class FixedCurrencies extends Part {
    private static final List<ObjectNode> CURRENCIES = List.of(currency("CHF", "Swiss franc"), currency("EUR", "Euro"));

    FixedCurrencies(Resource resource) {
      super(resource, Hook.Layer.DRIVEN);
    }

    @Override
    protected void list(Call<Query, Page> call) {
      call.output(new Page(CURRENCIES, CURRENCIES.size()));
    }

    @Override
    protected void read(Call<String, ObjectNode> call) {
      call.output(CURRENCIES.stream()
          .filter(currency -> currency.path("id").asText().equals(call.input())).findFirst().orElse(null));
    }

    private static ObjectNode currency(String id, String name) {
      return JsonNodeFactory.instance.objectNode().put("id", id).put("name", name);
    }
  }
}
