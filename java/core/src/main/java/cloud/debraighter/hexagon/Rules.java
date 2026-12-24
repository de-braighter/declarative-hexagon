package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Kind;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.rules.RuleComposition;
import cloud.debraighter.hexagon.rules.RuleOutput;
import cloud.debraighter.hexagon.rules.VersionedPlan;
import cloud.debraighter.hexagon.rules.VersionedRules;
import cloud.debraighter.hexagon.rules.JsonLogicProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Links a declared rule to the facts available at a hook. */
final class Rules {
  private static final Set<String> POINTS = Set.of("usecase.beforeCreate", "usecase.beforeUpdate");

  record Binding(String rule, String composition, String selector, Map<String, JsonNode> inputs,
      String allow, Map<String, String> store, List<Example> checks) {
    Binding {
      // The file order of the outputs decides which problem is named first, as in every other build (BIND.md Amendment 3).
      store = store == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(store));
      checks = checks == null ? List.of() : List.copyOf(checks);
    }
  }
  record Example(ObjectNode proposed, ObjectNode stored, boolean allowed, ObjectNode outputs) {}

  private final Map<String, Plan> definitions;
  private final Map<String, RuleComposition> compositions;
  private final VersionedRules versions;
  private final Map<String, JsonNode> context;
  private final Path weave;
  private final Path archive;

  private Rules(Map<String, Plan> definitions, Map<String, RuleComposition> compositions,
      VersionedRules versions, Map<String, JsonNode> context, Path weave, Path archive) {
    this.definitions = definitions;
    this.compositions = compositions;
    this.versions = versions;
    this.context = context == null ? Map.of() : Map.copyOf(context);
    this.weave = weave;
    this.archive = archive;
  }

  static Rules compile(Path document, Path compositionDocument, Path pins,
      Map<String, Path> schemas, Map<String, JsonNode> context, Path weave, Path archive) throws IOException {
    require(compositionDocument == null || document != null, "compositions require a rule library");
    require(pins == null || document != null, "pins require a rule library");
    VersionedRules versions = pins == null ? null : VersionedRules.load(document, pins, schemas);
    Map<String, Plan> definitions = versions != null ? versions.definitions()
        : document == null ? Map.of() : RuleCompiler.compile(document, schemas);
    Map<String, RuleComposition> compositions = compositionDocument == null ? Map.of()
        : RuleComposition.compile(compositionDocument, definitions);
    return new Rules(definitions, compositions, versions, context, weave, archive);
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
        for (int index = 0; index < binding.checks().size(); index++) {
          Example example = binding.checks().get(index);
          try {
            checked.check(example.proposed(), example.stored(), example.allowed(),
                example.outputs() == null ? JsonNodeFactory.instance.objectNode() : example.outputs());
          } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("example " + (index + 1) + ": " + error.getMessage(), error);
          }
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
    int selected = (binding.rule() == null ? 0 : 1) + (binding.composition() == null ? 0 : 1)
        + (binding.selector() == null ? 0 : 1);
    require(selected == 1, "expected exactly one rule, composition or selector");
    Plan rule = binding.rule() == null ? null : definitions.get(binding.rule());
    RuleComposition composition = binding.composition() == null ? null : compositions.get(binding.composition());
    require(binding.rule() == null || rule != null, "unknown rule '" + binding.rule() + "'");
    require(binding.composition() == null || composition != null, "unknown composition '" + binding.composition() + "'");
    require(binding.selector() == null || versions != null, "version selectors require trusted pins");
    VersionedPlan versioned = binding.selector() == null ? null : versions.selector(binding.selector());
    Type result;
    Map<String, Type> inputs;
    String name;
    if (versioned != null) {
      result = versioned.returns();
      if (archive != null) {
        Map<String, Type> fields = new LinkedHashMap<>(result.fields());
        fields.put("evidence", Type.scalar(Kind.STRING));
        result = new Type(Kind.OBJECT, false, fields, fields.keySet(), null, List.of(),
            null, null, null, null, false, false);
      }
      inputs = versioned.inputs();
      name = binding.selector();
    } else {
      Plan root = rule == null ? composition.order().getLast() : rule;
      result = root.returns();
      if (result == null) result = root.finish() == null ? root.body().type() : root.finish().type();
      inputs = rule == null ? composition.inputs() : rule.inputs();
      name = rule == null ? binding.composition() : binding.rule();
    }
    String allow = binding.allow();
    if (versioned != null) {
      require(allow == null || allow.equals("allowed"), "versioned binding requires allow: allowed");
      allow = "allowed";
    } else if (allow == null && binding.store().isEmpty()) {
      allow = "$";
    }
    if (allow != null) {
      Type verdict = RuleOutput.selectType(result, allow);
      require(verdict.kind() == Kind.BOOLEAN, "a write hook requires a boolean result at '" + allow + "'");
    }
    require(inputs.keySet().equals(binding.inputs().keySet()), "expected inputs " + new TreeSet<>(inputs.keySet()));
    Map<String, RuleBinding.Source> sources = new LinkedHashMap<>();
    binding.inputs().forEach((argument, source) -> sources.put(argument, source(entry, source, inputs.get(argument))));
    Type resultType = result;
    Map<String, RuleOutput> outputs = new LinkedHashMap<>();
    binding.store().forEach((property, path) -> outputs.put(property, output(entry, state, property, path, resultType)));
    return new RuleBinding(name, sources, rule, composition, versioned, allow, outputs,
        versioned == null ? null : archive);
  }

  private RuleBinding.Source source(Contract.Entry entry, JsonNode specification, Type expected) {
    if (specification.isTextual()) return source(entry, specification.asText(), expected);
    String location = specification.path("jsonLogic").asText();
    Map<String, Type> contracts = new LinkedHashMap<>();
    Map<String, RuleBinding.Source> arguments = new LinkedHashMap<>();
    specification.path("inputs").properties().forEach(argument -> {
      String source = argument.getValue().asText();
      Type contract = providerInputType(entry, source);
      contracts.put(argument.getKey(), contract);
      arguments.put(argument.getKey(), source(entry, source, contract));
    });
    try {
      JsonLogicProvider provider = JsonLogicProvider.load(weave.resolveSibling(location), contracts, expected);
      return new RuleBinding.Source(RuleBinding.Kind.JSON_LOGIC, location, null, provider, arguments);
    } catch (IOException failure) {
      throw new IllegalArgumentException("Cannot read JsonLogic document '" + location + "'", failure);
    }
  }

  private Type providerInputType(Contract.Entry entry, String source) {
    require(source.matches("(proposed|stored|context)\\.[^.]+"), "invalid JsonLogic input source '" + source + "'");
    String property = source.substring(source.indexOf('.') + 1);
    JsonNode schema = source.startsWith("context.") ? context.get(property) : entry.properties().get(property);
    require(schema != null, "unknown JsonLogic input source '" + source + "'");
    String type = source.startsWith("context.")
        ? schema.isTextual() ? "string" : schema.isBoolean() ? "boolean" : schema.isIntegralNumber() ? "integer" : "number"
        : schema.path("type").asText();
    Kind kind = switch (type) {
      case "string" -> Kind.STRING;
      case "boolean" -> Kind.BOOLEAN;
      case "integer" -> Kind.INTEGER;
      case "number" -> Kind.NUMBER;
      default -> throw new IllegalArgumentException("Expected scalar JsonLogic input '" + source + "'");
    };
    return Type.scalar(kind);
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
