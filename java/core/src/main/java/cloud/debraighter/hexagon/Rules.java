package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel.Kind;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Links a declared rule to the facts available at a hook. */
final class Rules {
  private static final Set<String> POINTS = Set.of("usecase.beforeCreate", "usecase.beforeUpdate");

  record Binding(String rule, Map<String, String> inputs) {}

  private final Map<String, Plan> definitions;

  private Rules(Map<String, Plan> definitions) {
    this.definitions = definitions;
  }

  static Rules empty() {
    return new Rules(Map.of());
  }

  static Rules compile(Path document, Map<String, Path> schemas) throws IOException {
    return new Rules(RuleCompiler.compile(document, schemas));
  }

  Map<String, RuleBinding> bind(
      Contract.Entry entry, Map<String, String> hooks, Map<String, Binding> bindings) {
    hooks.forEach((point, name) -> {
      require(!definitions.containsKey(name) || bindings.containsKey(name),
          "hook '" + name + "' needs a rule binding");
    });
    Map<String, RuleBinding> result = new LinkedHashMap<>();
    bindings.forEach((name, binding) -> {
      require(hooks.containsValue(name), "rule binding '" + name + "' has no hook");
      hooks.forEach((point, hook) -> {
        if (hook.equals(name)) {
          require(POINTS.contains(point), "rule binding '" + name + "' does not fit " + point
              + ": only usecase.beforeCreate and usecase.beforeUpdate are supported");
        }
      });
      try {
        result.put(name, bind(entry, binding));
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException("rule binding '" + name + "': " + error.getMessage(), error);
      }
    });
    return Map.copyOf(result);
  }

  private RuleBinding bind(Contract.Entry entry, Binding binding) {
    Plan rule = definitions.get(binding.rule());
    require(rule != null, "unknown rule '" + binding.rule() + "'");
    Type result = rule.finish() == null ? rule.body().type() : rule.finish().type();
    require(result.kind() == Kind.BOOLEAN, "a write hook requires a boolean result");
    require(rule.inputs().keySet().equals(binding.inputs().keySet()),
        "expected inputs " + new TreeSet<>(rule.inputs().keySet()));
    Map<String, String> sources = new LinkedHashMap<>();
    binding.inputs().forEach((name, source) -> sources.put(name, source(entry, source, rule.inputs().get(name))));
    return new RuleBinding(binding.rule(), sources, rule);
  }

  private static String source(Contract.Entry entry, String source, Type expected) {
    require(source.startsWith("proposed."), "expected a proposed input source, got '" + source + "'");
    String property = source.substring("proposed.".length());
    JsonNode schema = entry.properties().get(property);
    require(schema != null && !schema.path("nullable").asBoolean()
            && !schema.path("readOnly").asBoolean()
            && entry.schema().path("required").valueStream().anyMatch(name -> name.asText().equals(property)),
        "expected a required writable non-null source, got '" + source + "'");
    String kind = schema.path("type").asText();
    boolean compatible = switch (expected.kind()) {
      case INTEGER -> kind.equals("integer");
      case NUMBER -> kind.equals("number") || kind.equals("integer");
      case STRING -> kind.equals("string");
      case BOOLEAN -> kind.equals("boolean");
      default -> false;
    };
    require(compatible, "incompatible source '" + source + "' for " + expected.kind());
    require(satisfies(schema, expected), "source '" + source + "' allows values outside the rule input contract");
    return property;
  }

  private static boolean satisfies(JsonNode schema, Type expected) {
    if (!expected.choices().isEmpty() && (!schema.path("enum").isArray()
        || schema.path("enum").isEmpty()
        || !schema.path("enum").valueStream().allMatch(label -> label.isTextual()
            && expected.choices().contains(label.asText())))) {
      return false;
    }
    if (!bound(schema, "minimum", "exclusiveMinimum", expected.minimum(), true)
        || !bound(schema, "maximum", "exclusiveMaximum", expected.maximum(), false)) {
      return false;
    }
    if (expected.minLength() != null && schema.path("minLength").asInt(0) < expected.minLength()) return false;
    return expected.maxLength() == null
        || schema.has("maxLength") && schema.path("maxLength").asInt() <= expected.maxLength();
  }

  private static boolean bound(JsonNode schema, String inclusive, String exclusive, String expected, boolean lower) {
    if (expected == null) return true;
    BigDecimal limit = new BigDecimal(expected);
    return java.util.stream.Stream.of(schema.path(inclusive), schema.path(exclusive))
        .filter(JsonNode::isNumber).anyMatch(value ->
            lower ? value.decimalValue().compareTo(limit) >= 0 : value.decimalValue().compareTo(limit) <= 0);
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
