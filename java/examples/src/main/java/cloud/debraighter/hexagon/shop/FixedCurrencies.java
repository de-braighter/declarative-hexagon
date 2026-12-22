package cloud.debraighter.hexagon.shop;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/** Replaces the driven adapter for currencies. The contract offers reading only. */
final class FixedCurrencies extends Part {
  private static final List<ObjectNode> CURRENCIES =
      List.of(currency("CHF", "Swiss franc"), currency("EUR", "Euro"));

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
        .filter(currency -> currency.path("id").asText().equals(call.input()))
        .findFirst().orElse(null));
  }

  private static ObjectNode currency(String id, String name) {
    return JsonNodeFactory.instance.objectNode().put("id", id).put("name", name);
  }
}
