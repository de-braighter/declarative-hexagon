package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Kind;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.rules.RuleComposition;
import cloud.debraighter.hexagon.rules.RuleOutput;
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

  record Binding(String rule, String composition, Map<String, String> inputs,
      String allow, Map<String, String> store) {
    Binding {
      store = store == null ? Map.of() : Map.copyOf(store);
    }
  }

  private final Map<String, Plan> definitions;
  private final Map<String, RuleComposition> compositions;
  private final Map<String, JsonNode> context;

  private Rules(Map<String, Plan> definitions, Map<String, RuleComposition> compositions, Map<String, JsonNode> context) {
    this.definitions = definitions;
    this.compositions = compositions;
    this.context = context == null ? Map.of() : Map.copyOf(context);
  }

  static Rules compile(Path document, Path compositionDocument,
      Map<String, Path> schemas, Map<String, JsonNode> context) throws IOException {
    require(compositionDocument == null || document != null, "compositions require a rule library");
    Map<String, Plan> definitions = document == null ? Map.of() : RuleCompiler.compile(document, schemas);
    Map<String, RuleComposition> compositions = compositionDocument == null ? Map.of()
        : RuleComposition.compile(compositionDocument, definitions);
    return new Rules(definitions, compositions, context);
  }

  Map<String, RuleBinding> bind(
      Contract.Entry entry, Resource.Delegates delegates, Map<String, String> hooks,
      Map<String, Binding> bindings, String state) {
    hooks.forEach((point, name) -> {
      require(!(definitions.containsKey(name) || compositions.containsKey(name)) || bindings.containsKey(name),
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
        RuleBinding checked = bind(entry, binding, state);
        if (checked.usesStored()) {
          require(delegates.usecase().equals(Registry.CRUD) && delegates.driven().equals(Registry.SQL),
              "stored inputs require the default CRUD and SQL delegates");
          require(hooks.entrySet().stream().filter(point -> name.equals(point.getValue()))
                  .allMatch(point -> point.getKey().equals("usecase.beforeUpdate")),
              "stored inputs require usecase.beforeUpdate");
          require(!hooks.containsKey("driven.beforeRead") && !hooks.containsKey("driven.afterRead"),
              "stored inputs require an authoritative read without driven read hooks");
        }
        if (checked.hasOutputs()) {
          require(delegates.usecase().equals(Registry.CRUD) && delegates.driven().equals(Registry.SQL),
              "managed outputs require the default CRUD and SQL delegates");
          require(entry.operations().stream().noneMatch(operation -> operation == Operation.UPDATE || operation.action)
                  || !hooks.containsKey("driven.beforeRead") && !hooks.containsKey("driven.afterRead"),
              "managed outputs require an authoritative read without driven read hooks");
        }
        result.put(name, checked);
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException("rule binding '" + name + "': " + error.getMessage(), error);
      }
    });
    checkCreateOutputs(entry, hooks, result);
    return Map.copyOf(result);
  }

  private static void checkCreateOutputs(Contract.Entry entry, Map<String, String> hooks,
      Map<String, RuleBinding> bindings) {
    if (!entry.operations().contains(Operation.CREATE)) return;
    Set<String> required = new TreeSet<>();
    for (RuleBinding binding : bindings.values()) {
      binding.outputs().keySet().stream().filter(property -> required(entry, property)).forEach(required::add);
    }
    RuleBinding create = bindings.get(hooks.get("usecase.beforeCreate"));
    if (create != null) required.removeAll(create.outputs().keySet());
    require(required.isEmpty(), "required managed outputs must be initialized on create: " + required);
  }

  private RuleBinding bind(Contract.Entry entry, Binding binding, String state) {
    require((binding.rule() == null) != (binding.composition() == null),
        "expected exactly one rule or composition");
    Plan rule = binding.rule() == null ? null : definitions.get(binding.rule());
    RuleComposition composition = binding.composition() == null ? null : compositions.get(binding.composition());
    require(binding.rule() == null || rule != null, "unknown rule '" + binding.rule() + "'");
    require(binding.composition() == null || composition != null, "unknown composition '" + binding.composition() + "'");
    Plan root = rule == null ? composition.order().getLast() : rule;
    Type result = root.returns();
    if (result == null) result = root.finish() == null ? root.body().type() : root.finish().type();
    String allow = binding.allow();
    if (allow == null && binding.store().isEmpty()) allow = "$";
    if (allow != null) {
      Type verdict = RuleOutput.selectType(result, allow);
      require(verdict.kind() == Kind.BOOLEAN, "a write hook requires a boolean result at '" + allow + "'");
    }
    Map<String, Type> inputs = rule == null ? composition.inputs() : rule.inputs();
    require(inputs.keySet().equals(binding.inputs().keySet()), "expected inputs " + new TreeSet<>(inputs.keySet()));
    Map<String, RuleBinding.Source> sources = new LinkedHashMap<>();
    binding.inputs().forEach((name, source) -> sources.put(name, source(entry, source, inputs.get(name))));
    Type resultType = result;
    Map<String, RuleOutput> outputs = new LinkedHashMap<>();
    binding.store().forEach((property, path) -> outputs.put(property, output(entry, state, property, path, resultType)));
    return new RuleBinding(rule == null ? binding.composition() : binding.rule(), sources, rule, composition, allow, outputs);
  }

  private static RuleOutput output(Contract.Entry entry, String state, String property, String path, Type result) {
    require(!property.equals("id") && !property.equals(state), "cannot store a rule output in '" + property + "'");
    JsonNode schema = entry.properties().get(property);
    require(schema != null && schema.path("readOnly").asBoolean() && !schema.path("writeOnly").asBoolean(),
        "expected a read-only output property, got '" + property + "'");
    Type target;
    try {
      require(!schema.has("enum") || schema.path("enum").isArray()
              && schema.path("enum").valueStream().allMatch(JsonNode::isTextual),
          "expected a string enumeration");
      target = RuleCompiler.outputType(schemaMap(schema));
    } catch (IllegalArgumentException error) {
      throw new IllegalArgumentException("output property '" + property + "': " + error.getMessage(), error);
    }
    Type source = RuleOutput.selectType(result, path);
    require(target.kind() == source.kind() || target.kind() == Kind.NUMBER && source.kind() == Kind.INTEGER,
        "incompatible result path '" + path + "' for output property '" + property + "'");
    require(target.choices().isEmpty() || source.choices().isEmpty() || target.choices().containsAll(source.choices()),
        "result path '" + path + "' includes values outside the output enumeration for '" + property + "'");
    return new RuleOutput(path, target);
  }

  /** Rule contracts use textual scalars in their schema representation. */
  private static Map<String, Object> schemaMap(JsonNode schema) {
    Map<String, Object> value = new LinkedHashMap<>();
    schema.properties().forEach(entry -> value.put(entry.getKey(), schemaValue(entry.getValue())));
    return value;
  }

  private static Object schemaValue(JsonNode node) {
    if (node.isObject()) return schemaMap(node);
    if (node.isArray()) return node.valueStream().map(Rules::schemaValue).toList();
    return node.asText();
  }

  private static boolean required(Contract.Entry entry, String property) {
    return entry.schema().path("required").valueStream().anyMatch(name -> name.asText().equals(property));
  }

  private RuleBinding.Source source(Contract.Entry entry, String source, Type expected) {
    require(source.matches("(proposed|stored|context)\\.[^.]+"), "invalid rule input source '" + source + "'");
    int separator = source.indexOf('.');
    String property = source.substring(separator + 1);
    if (source.startsWith("context.")) {
      require(context.containsKey(property), "unknown context source '" + source + "'");
      Object value = RuleBinding.scalar(context.get(property));
      Kernel.bind(Map.of(source, expected), Map.of(source, value));
      return new RuleBinding.Source(RuleBinding.Kind.CONTEXT, property, value);
    }
    boolean stored = source.startsWith("stored.");
    JsonNode schema = entry.properties().get(property);
    require(schema != null && !schema.path("nullable").asBoolean()
            && !schema.path(stored ? "writeOnly" : "readOnly").asBoolean()
            && required(entry, property),
        "expected a required " + (stored ? "readable" : "writable") + " non-null source, got '" + source + "'");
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
    return new RuleBinding.Source(stored ? RuleBinding.Kind.STORED : RuleBinding.Kind.PROPOSED, property, null);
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
