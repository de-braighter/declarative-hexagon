package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static cloud.debraighter.hexagon.RuleBinding.*;

/** Compiles the supported expressions and checks how a resource supplies their inputs. */
final class Rules {
  private static final String IDENTIFIER = "[A-Za-z_][A-Za-z0-9_]*";
  private static final String OPERAND = "(" + IDENTIFIER + "|[+-]?[0-9]+)";
  private static final Pattern COMPARISON =
      Pattern.compile("\\s*" + OPERAND + "\\s*(<=|>=|==|!=|<|>)\\s*" + OPERAND + "\\s*");
  private static final Set<String> POINTS = Set.of("usecase.beforeCreate", "usecase.beforeUpdate");
  private static final Set<String> KEYS = Set.of("inputs", "guard", "result", "returns");

  record Binding(String rule, Map<String, String> inputs) {}

  private record Definition(Set<String> inputs, Comparison guard, Comparison result) {}

  private final Map<String, Definition> definitions;

  private Rules(Map<String, Definition> definitions) {
    this.definitions = definitions;
  }

  static Rules empty() {
    return new Rules(Map.of());
  }

  static Rules compile(JsonNode document) {
    require(document != null && document.isObject() && !document.isEmpty(), "rules must be a nonempty mapping");
    Map<String, Definition> definitions = new LinkedHashMap<>();
    document.properties().forEach(rule -> {
      String name = rule.getKey();
      try {
        require(name.matches(IDENTIFIER), "expected a rule identifier");
        definitions.put(name, compileRule(rule.getValue()));
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException("Rule '" + name + "': " + error.getMessage(), error);
      }
    });
    return new Rules(definitions);
  }

  private static Definition compileRule(JsonNode rule) {
    require(rule.isObject(), "expected a rule mapping");
    require(rule.properties().stream().allMatch(field -> KEYS.contains(field.getKey())), "unknown rule entry");
    require(rule.path("inputs").isObject(), "expected an inputs mapping");
    require(!rule.has("returns") || rule.path("returns").asText().equals("boolean"), "expected a boolean return type");
    Set<String> inputs = new HashSet<>();
    rule.path("inputs").properties().forEach(input -> {
      require(input.getKey().matches(IDENTIFIER), "invalid input name '" + input.getKey() + "'");
      require(input.getValue().isTextual() && input.getValue().asText().equals("integer"),
          "input '" + input.getKey() + "' must be an integer");
      inputs.add(input.getKey());
    });
    return new Definition(Set.copyOf(inputs), rule.has("guard") ? compare(rule.get("guard"), inputs, "guard") : null,
        compare(rule.path("result"), inputs, "result"));
  }

  private static Comparison compare(JsonNode expression, Set<String> inputs, String field) {
    require(expression.isTextual(), "expected an integer comparison for " + field);
    Matcher match = COMPARISON.matcher(expression.asText());
    require(match.matches(), "invalid integer comparison in " + field + ": " + expression.asText());
    Operator operator = switch (match.group(2)) {
      case "<" -> Operator.LT;
      case "<=" -> Operator.LE;
      case "==" -> Operator.EQ;
      case "!=" -> Operator.NE;
      case ">=" -> Operator.GE;
      case ">" -> Operator.GT;
      default -> throw new IllegalStateException();
    };
    return new Comparison(operand(match.group(1), inputs), operator, operand(match.group(3), inputs));
  }

  private static Operand operand(String text, Set<String> inputs) {
    if (text.matches(IDENTIFIER)) {
      require(inputs.contains(text), "unknown input '" + text + "'");
      return new Input(text);
    }
    try {
      return new Literal(Long.parseLong(text));
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException("integer literal out of range: " + text, error);
    }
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
    Definition rule = definitions.get(binding.rule());
    require(rule != null, "unknown rule '" + binding.rule() + "'");
    require(rule.inputs().equals(binding.inputs().keySet()), "expected inputs " + new java.util.TreeSet<>(rule.inputs()));
    Map<String, String> sources = new LinkedHashMap<>();
    binding.inputs().forEach((name, source) -> sources.put(name, source(entry, source)));
    return new RuleBinding(binding.rule(), sources, rule.guard(), rule.result());
  }

  private static String source(Contract.Entry entry, String source) {
    require(source.startsWith("proposed."), "expected a proposed input source, got '" + source + "'");
    String property = source.substring("proposed.".length());
    JsonNode schema = entry.properties().get(property);
    require(schema != null && schema.path("type").asText().equals("integer") && !schema.path("nullable").asBoolean()
            && !schema.path("readOnly").asBoolean()
            && entry.schema().path("required").valueStream().anyMatch(name -> name.asText().equals(property)),
        "expected a required writable integer source, got '" + source + "'");
    return property;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
