package cloud.debraighter.hexagon.shop;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Weaver;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** The weaver checks declared hooks. Only the shop knows which ones must be present. */
public final class ShopBindings {
  private static final String CONTRACTS = "/contracts";

  private ShopBindings() {}

  /** The readable Spring shop takes its bindings at generation time. */
  public static void main(String[] args) throws IOException {
    var declarations = Declarations.read(Path.of(args[0]));
    if (!declarations.problems().isEmpty()) {
      throw new IllegalArgumentException(args[0] + ": " + String.join(", ", declarations.problems()));
    }
    requireDurationRule(declarations.resources().get(CONTRACTS));
  }

  /** The standalone and slim shops take their bindings at startup. */
  public static void check(Map<String, Weaver.Woven> woven) {
    var contracts = woven.get(CONTRACTS);
    requireDurationRule(contracts == null ? null : contracts.resource());
  }

  private static void requireDurationRule(Resource contracts) {
    for (String point : List.of("usecase.beforeCreate", "usecase.beforeUpdate")) {
      if (contracts == null || !"limitDuration".equals(contracts.hookNames().get(point))
          || !contracts.ruleBindings().containsKey("limitDuration")) {
        throw new IllegalArgumentException(CONTRACTS + " requires " + point + ": limitDuration");
      }
    }
  }
}
