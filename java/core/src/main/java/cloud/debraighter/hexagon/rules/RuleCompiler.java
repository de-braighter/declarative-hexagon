package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.ExpressionParser.expression;
import static cloud.debraighter.hexagon.rules.Kernel.Kind.*;
import static cloud.debraighter.hexagon.rules.RuleYaml.*;

import cloud.debraighter.hexagon.rules.Kernel.Expr;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Compiles named rules into the same checked representation for interpretation and generation. */
public final class RuleCompiler {
  private static final Set<String> COMMON = Set.of("inputs", "guard", "derive", "templates", "returns");
  private static final Set<String> FOLD = Set.of("fold", "seed", "step");
  private static final Set<String> FOLD_WITH_FINISH = Set.of("fold", "seed", "step", "finish");

  private RuleCompiler() {}

  /** Check a resolved managed-property schema using the same contract subset as rule results. */
  public static Type outputType(Map<String, Object> schema) {
    return RuleTypes.outputType(schema);
  }

  /** The output at a path of the result, which a property with this schema stores. */
  public static RuleOutput output(String path, Type target, Object format) {
    return new RuleOutput(path, target, RuleTypes.DATE.equals(format));
  }

  public static Map<String, Plan> compile(Path rules) throws IOException {
    return compile(rules, Map.of());
  }

  /** The schema names match the prefix of references such as shop#/components/schemas/Article. */
  public static Map<String, Plan> compile(Path rules, Map<String, Path> schemas) throws IOException {
    return compile(RuleYaml.read(rules), new RuleTypes(schemas));
  }

  static Map<String, Plan> compile(Map<String, Object> source, RuleTypes types) {
    require(!source.isEmpty(), "expected named rules");
    Map<String, Plan> plans = new LinkedHashMap<>();
    source.forEach((name, value) -> {
      try {
        ExpressionParser.checkName(name);
        plans.put(name, plan(name, mapping(value, name), types));
      } catch (IllegalArgumentException failure) {
        throw new IllegalArgumentException("Rule '" + name + "': " + failure.getMessage(), failure);
      }
    });
    return Collections.unmodifiableMap(plans);
  }

  private static Plan plan(String name, Map<String, Object> spec, RuleTypes types) {
    Set<String> remaining = new java.util.HashSet<>(spec.keySet());
    remaining.removeAll(COMMON);
    require(remaining.equals(Set.of("result")) || remaining.equals(FOLD) || remaining.equals(FOLD_WITH_FINISH),
        "expected result or fold, seed, step and optional finish, got " + remaining);

    Map<String, Type> inputs = new LinkedHashMap<>();
    Map<String, Expr> scope = new LinkedHashMap<>();
    mapping(spec.get("inputs"), "inputs").forEach((key, value) -> {
      ExpressionParser.checkName(key);
      Type type = types.contract(value);
      inputs.put(key, type);
      scope.put(key, ref(key, type));
    });
    Type returns = spec.containsKey("returns") ? types.contract(spec.get("returns")) : null;
    Map<String, String> templates = new LinkedHashMap<>();
    mapping(spec.getOrDefault("templates", Map.of()), "templates").forEach((key, value) -> {
      ExpressionParser.checkName(key);
      templates.put(key, text(value, key));
    });

    Expr guard = spec.containsKey("guard") ? scalar(spec.get("guard"), scope, templates) : null;
    require(guard == null || guard.type().kind() == BOOLEAN, "guard must be boolean");

    Map<String, Expr> derives = new LinkedHashMap<>();
    for (Object entry : sequence(spec.getOrDefault("derive", List.of()), "derive")) {
      var definition = mapping(entry, "derived binding");
      require(definition.size() == 1, "expected one derived binding");
      var binding = definition.entrySet().iterator().next();
      String key = binding.getKey();
      ExpressionParser.checkName(key);
      require(!scope.containsKey(key), "duplicate binding '" + key + "'");
      Object value = binding.getValue();
      Expr expr = value instanceof Map<?, ?> ? fold(mapping(value, key), scope, templates, null)
          : scalar(value, scope, templates);
      derives.put(key, expr);
      scope.put(key, ref(key, expr.type()));
    }

    Expr body;
    Expr finish = null;
    if (spec.containsKey("result")) {
      body = record(spec.get("result"), scope, templates);
    } else {
      Map<String, Object> parts = new LinkedHashMap<>();
      FOLD.forEach(key -> parts.put(key, spec.get(key)));
      body = fold(parts, scope, templates, returns);
      if (spec.containsKey("finish")) {
        finish = record(spec.get("finish"), Map.of("acc", ref("acc", body.type())), templates);
      }
    }
    require(returns == null || returns.sameShape((finish == null ? body : finish).type()), "return type mismatch");
    return new Plan(name, inputs, returns, guard, derives, body, finish);
  }

  private static Expr ref(String name, Type type) {
    return expression("ref", type, name);
  }

  private static Expr scalar(Object value, Map<String, Expr> scope, Map<String, String> templates) {
    return ExpressionParser.parse(text(value, "expression"), scope, templates);
  }

  private static Expr record(Object value, Map<String, Expr> scope, Map<String, String> templates) {
    if (!(value instanceof Map<?, ?>)) return scalar(value, scope, templates);
    Map<String, Expr> fields = new LinkedHashMap<>();
    mapping(value, "record").forEach((key, part) -> fields.put(key, scalar(part, scope, templates)));
    return new Expr("record", RuleTypes.record(fields), null, List.of(), fields);
  }

  private static Expr fold(Map<String, Object> parts, Map<String, Expr> scope, Map<String, String> templates,
                           Type expected) {
    require(parts.keySet().equals(FOLD), "expected fold, seed and step");
    Expr source = scalar(parts.get("fold"), scope, templates);
    boolean collection = source.type().kind() == ARRAY;
    require(collection || source.type().kind() == INTEGER || source.type().kind() == NUMBER,
        "expected count or array");
    Expr seed;
    if (parts.get("seed") instanceof List<?> list && list.isEmpty()) {
      require(expected != null && expected.kind() == ARRAY, "empty array needs an array return type");
      seed = expression("empty", expected, null);
    } else {
      seed = record(parts.get("seed"), scope, templates);
    }
    Map<String, Expr> local = new LinkedHashMap<>(scope);
    local.put("acc", ref("acc", seed.type()));
    if (collection) {
      require(source.op().equals("ref"), "bind the array before folding");
      local.remove(source.token());
      local.put("item", ref("item", source.type().item()));
    }
    Expr step = record(parts.get("step"), local, templates);
    require(seed.type().sameShape(step.type()), "step changes accumulator type");
    return expression("fold", seed.type(), null, source, seed, step);
  }
}
