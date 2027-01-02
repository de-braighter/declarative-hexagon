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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Links a declared rule to the facts available at a hook. */
final class Rules {
  record Binding(String rule, String composition, String selector, Map<String, JsonNode> inputs,
      String allow, Map<String, String> store, RuleBinding.Refusal refusal, List<Example> checks) {
    Binding {
      // The file order of the outputs decides which problem is named first, as in every other build (BIND.md Amendment 3).
      store = store == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(store));
      checks = checks == null ? List.of() : List.copyOf(checks);
    }
  }
  record Example(ObjectNode proposed, ObjectNode stored, ObjectNode input, ObjectNode others, boolean allowed, ObjectNode outputs) {}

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
      Map<String, Binding> bindings, String state, Map<String, Resource.Transition> transitions, RuleQuestion.Others others) {
    hooks.forEach((point, name) -> {
      require(!(definitions.containsKey(name) || compositions.containsKey(name)) || bindings.containsKey(name),
          "hook '" + name + "' needs a rule binding");
    });
    Map<String, RuleBinding> result = new LinkedHashMap<>();
    bindings.forEach((name, binding) -> {
      require(hooks.containsValue(name), "rule binding '" + name + "' has no hook");
      List<Operation<?, ?>> actions = actions(name, hooks);
      try {
        RuleBinding checked = bind(entry, binding, state, actions, earlier(entry, state, transitions, actions), others);
        require(actions.isEmpty() || delegates.usecase().equals(Registry.CRUD),
            "a rule on an action requires the default CRUD delegate");
        if (checked.usesStored()) {
          require(delegates.usecase().equals(Registry.CRUD) && delegates.driven().equals(Registry.SQL),
              "stored inputs require the default CRUD and SQL delegates");
          require(!actions.isEmpty() || hooks.entrySet().stream().filter(point -> name.equals(point.getValue()))
                  .allMatch(point -> point.getKey().equals("usecase.beforeUpdate")),
              "stored inputs require usecase.beforeUpdate");
          require(!hooks.containsKey("driven.beforeRead") && !hooks.containsKey("driven.afterRead"),
              "stored inputs require an authoritative read without driven read hooks");
        }
        require(checked.asks().isEmpty() || delegates.usecase().equals(Registry.CRUD) && delegates.driven().equals(Registry.SQL),
            "inputs of other items require the default CRUD and SQL delegates");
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
            require(actions.isEmpty() ? example.proposed() != null : example.input() != null,
                actions.isEmpty() ? "expected 'proposed'" : "expected 'input', as an action proposes no item");
            checked.check(new RuleBinding.Facts(example.proposed(), example.stored(), example.input(), example.others()), example.allowed(),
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
    // Handwritten code may fill what no rule and no action does.
    boolean declared = result.keySet().containsAll(hooks.values()) && delegates.driving().equals(Registry.REST);
    if (declared && entry.operations().contains(Operation.CREATE)) checkStored(entry, hooks, result, state, transitions);
    return Map.copyOf(result);
  }

  /** Reads what a total of an item asks at each read. */
  RuleQuestion total(Contract.Entry entry, JsonNode specification, Kind kind, Map<String, Resource.Transition> transitions,
      RuleQuestion.Others others) {
    RuleQuestion total = RuleQuestion.of(others, specification, Type.scalar(kind), "stored", (source, type) -> {
      require(source.matches("(?s)(stored|context)\\..*"), "source '" + source + "': a total reads the stored item and the context only");
      return source(entry, source, type, List.of(), transitions, false);
    });
    // The schema of the weave file allows nothing else.
    require(total != null, "expected a sum or a count");
    return total;
  }

  /** The actions that the rule stands before. One that stands before an action stands before nothing else. */
  private static List<Operation<?, ?>> actions(String name, Map<String, String> hooks) {
    List<Operation<?, ?>> actions = new ArrayList<>();
    boolean writes = false;
    for (var hook : hooks.entrySet()) {
      if (!hook.getValue().equals(name)) continue;
      Hook.Point point = Hook.Point.parse(hook.getKey()).orElse(null);
      boolean before = point != null && point.layer() == Hook.Layer.USECASE && point.phase() == Hook.Phase.BEFORE;
      boolean write = before && (point.operation() == Operation.CREATE || point.operation() == Operation.UPDATE);
      require(write || before && point.operation().action, "rule binding '" + name + "' does not fit " + hook.getKey()
          + ": only usecase.beforeCreate, usecase.beforeUpdate and usecase.before with an action are supported");
      writes |= write;
      if (!write) actions.add(point.operation());
    }
    require(!writes || actions.isEmpty(), "rule binding '" + name + "' stands before an action and before another write. "
        + "They have different inputs, so each needs a binding of its own, which may name the same rule");
    return actions;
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

  /** What a rule reads of the stored item must be there in every state in which it is asked. */
  private static void checkStored(Contract.Entry entry, Map<String, String> hooks, Map<String, RuleBinding> bindings,
      String state, Map<String, Resource.Transition> transitions) {
    RuleBinding create = bindings.get(hooks.get("usecase.beforeCreate"));
    bindings.forEach((name, binding) -> {
      List<Operation<?, ?>> actions = actions(name, hooks);
      for (String property : binding.storedProperties()) {
        boolean always = !entry.properties().get(property).path("readOnly").asBoolean() || property.equals("id") || property.equals(state)
            || create != null && create.outputs().containsKey(property);
        if (always) continue;
        Set<String> filled = writable(entry, state) ? Set.of() : filled(property, entry.properties().get(state), transitions.values());
        require(!actions.isEmpty() && actions.stream().allMatch(action -> isFilled(filled, transitions.get(action.segment()))),
            "nothing fills 'stored." + property + "' before rule binding '" + name + "' reads it");
      }
    });
  }

  /** Whether a client reaches each state without an action. On create the application gives the first one. */
  private static boolean writable(Contract.Entry entry, String state) {
    return state != null && entry.operations().contains(Operation.UPDATE)
        && entry.properties().containsKey(state) && !entry.properties().get(state).path("readOnly").asBoolean();
  }

  /** The actions that an item may have gone through when a rule before one of these actions is asked. */
  private static Map<String, Resource.Transition> earlier(Contract.Entry entry, String state,
      Map<String, Resource.Transition> transitions, List<Operation<?, ?>> actions) {
    if (actions.isEmpty() || writable(entry, state)) return transitions;
    Set<String> leading = new HashSet<>();
    actions.stream().map(action -> transitions.get(action.segment())).filter(Objects::nonNull).forEach(one -> leading.addAll(one.from()));
    boolean changed = true;
    while (changed) {
      changed = false;
      for (Resource.Transition one : transitions.values()) {
        if (leading.contains(one.to())) changed |= leading.addAll(one.from());
      }
    }
    return transitions.entrySet().stream().filter(one -> leading.contains(one.getValue().to()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /** What is wrong with an action that nobody has declared is said elsewhere. */
  private static boolean isFilled(Set<String> filled, Resource.Transition transition) {
    return transition == null || filled.containsAll(transition.from());
  }

  /** The states that an item reaches only with this property, because an action on the way there has set it. */
  private static Set<String> filled(String property, JsonNode states, Collection<Resource.Transition> transitions) {
    Set<String> filled = new HashSet<>();
    if (states == null) return filled;
    states.path("enum").forEach(one -> filled.add(one.asText()));
    filled.remove(states.path("default").asText());
    boolean changed = true;
    while (changed) {
      changed = false;
      for (Resource.Transition one : transitions) {
        // An action whose input is missing empties the property.
        boolean stays = one.set().containsKey(property) ? sets(one, property) : filled.containsAll(one.from());
        if (!stays) changed |= filled.remove(one.to());
      }
    }
    return filled;
  }

  private static boolean sets(Resource.Transition transition, String property) {
    String input = transition.set().get(property);
    return input != null && transition.input() != null && transition.input().required()
        && required(transition.input().schema(), input)
        && !RuleFit.nullable(Nested.resolved(transition.input().properties().get(input), transition.input().schema()));
  }

  private RuleBinding bind(Contract.Entry entry, Binding binding, String state, List<Operation<?, ?>> actions,
      Map<String, Resource.Transition> transitions, RuleQuestion.Others others) {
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
    binding.inputs().forEach((argument, source) -> sources.put(argument, source(entry, source, inputs.get(argument), actions, transitions, others)));
    require(actions.isEmpty() || binding.store().isEmpty(), "a rule on an action only decides. What the action keeps stands under its 'set'");
    require(binding.refusal() == null || allow != null, "refusal: the rule only stores and never says no. Name its verdict with allow");
    checkRefusal(entry, binding.refusal(), actions);
    Type resultType = result;
    Map<String, RuleOutput> outputs = new LinkedHashMap<>();
    binding.store().forEach((property, path) -> outputs.put(property, output(entry, state, property, path, resultType)));
    return new RuleBinding(name, sources, rule, composition, versioned, allow, outputs,
        versioned == null ? null : archive, binding.refusal());
  }

  /** The refusal stands at something that the caller can change. */
  private static void checkRefusal(Contract.Entry entry, RuleBinding.Refusal refusal, List<Operation<?, ?>> actions) {
    if (refusal == null || refusal.property() == null) return;
    String property = refusal.property();
    JsonNode schema = entry.properties().get(property);
    boolean known = actions.isEmpty() ? schema != null && !schema.path("readOnly").asBoolean()
        : actions.stream().allMatch(action -> entry.inputs().containsKey(action.segment())
            && entry.inputs().get(action.segment()).properties().containsKey(property)
            && !entry.inputs().get(action.segment()).properties().get(property).path("readOnly").asBoolean());
    require(known, "refusal: '" + property + "' is no " + (actions.isEmpty() ? "property that a caller can write" : "input of the action"));
  }

  private RuleBinding.Source source(Contract.Entry entry, JsonNode specification, Type expected, List<Operation<?, ?>> actions,
      Map<String, Resource.Transition> transitions, RuleQuestion.Others others) {
    RuleQuestion question = RuleQuestion.of(others, specification, expected, actions.isEmpty() ? "proposed" : "stored",
        (source, type) -> source(entry, source, type, actions, transitions, false));
    if (question != null) return new RuleBinding.Source(question);
    if (specification.isTextual()) return source(entry, specification.asText(), expected, actions, transitions, false);
    if (specification.has("first")) return first(entry, specification, expected, actions, transitions, others);
    String location = specification.path("jsonLogic").asText();
    Map<String, Type> contracts = new LinkedHashMap<>();
    Map<String, RuleBinding.Source> arguments = new LinkedHashMap<>();
    specification.path("inputs").properties().forEach(argument -> {
      String source = argument.getValue().asText();
      Type contract = providerInputType(entry, source);
      contracts.put(argument.getKey(), contract);
      arguments.put(argument.getKey(), source(entry, source, contract, actions, transitions, false));
    });
    try {
      JsonLogicProvider provider = JsonLogicProvider.load(weave.resolveSibling(location), contracts, expected);
      return new RuleBinding.Source(RuleBinding.Kind.JSON_LOGIC, location, null, provider, arguments, null);
    } catch (IOException failure) {
      throw new IllegalArgumentException("Cannot read JsonLogic document '" + location + "'", failure);
    }
  }

  /** The first of several sources that has a value, each of which may lack one, since a fixed value stands in at the end. */
  private RuleBinding.Source first(Contract.Entry entry, JsonNode specification, Type expected, List<Operation<?, ?>> actions,
      Map<String, Resource.Transition> transitions, RuleQuestion.Others others) {
    List<RuleBinding.Source> sources = new ArrayList<>();
    for (JsonNode one : specification.get("first")) {
      RuleQuestion question = RuleQuestion.referenced(others, one.asText(), expected, actions.isEmpty() ? "proposed" : "stored",
          (source, type) -> source(entry, source, type, actions, transitions, true), true);
      sources.add(question != null ? new RuleBinding.Source(question) : source(entry, one.asText(), expected, actions, transitions, true));
    }
    require(sources.stream().filter(source -> source.question() != null).count() <= 1, "first: only one source may ask another item");
    Object otherwise = RuleBinding.scalar(specification.get("else"));
    Kernel.bind(Map.of("else", expected), Map.of("else", otherwise));
    return RuleBinding.Source.first(sources, otherwise, specification.get("else").asText());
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
    return RuleCompiler.output(path, target, schema.path("format").asText());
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
    return required(entry.schema(), property);
  }

  private static boolean required(JsonNode schema, String property) {
    return schema.path("required").valueStream().anyMatch(name -> name.asText().equals(property));
  }

  /** @param optional whether something else stands in for a value that is missing */
  private RuleBinding.Source source(Contract.Entry entry, String source, Type expected, List<Operation<?, ?>> actions,
      Map<String, Resource.Transition> transitions, boolean optional) {
    require(source.matches("(proposed|stored|input|context)\\.[^.]+"), "invalid rule input source '" + source + "'");
    int separator = source.indexOf('.');
    String property = source.substring(separator + 1);
    if (source.startsWith("context.")) {
      require(context.containsKey(property), "unknown context source '" + source + "'");
      Object value = RuleBinding.scalar(context.get(property));
      Kernel.bind(Map.of(source, expected), Map.of(source, value));
      return new RuleBinding.Source(RuleBinding.Kind.CONTEXT, property, value);
    }
    if (source.startsWith("input.")) {
      require(!actions.isEmpty(), "source '" + source + "' exists before an action only");
      for (Operation<?, ?> action : actions) checkInput(entry.inputs().get(action.segment()), action, source, property, expected, optional);
      return new RuleBinding.Source(RuleBinding.Kind.INPUT, property, null);
    }
    boolean stored = source.startsWith("stored.");
    require(stored || actions.isEmpty(), "source '" + source + "' does not exist before an action, which proposes no item");
    JsonNode schema = entry.properties().get(property);
    String what = stored ? "readable" : "writable";
    require(schema != null && !schema.path(stored ? "writeOnly" : "readOnly").asBoolean()
            && (optional || !schema.path("nullable").asBoolean() && required(entry, property)),
        "expected a " + (optional ? what : "required " + what + " non-null") + " source, got '" + source + "'");
    String unfit = RuleFit.problem(schema, expected, entry.schema(), optional);
    require(unfit == null, "source '" + source + "' " + unfit);
    if (stored) checkSet(transitions, source, property, expected, optional);
    return new RuleBinding.Source(stored ? RuleBinding.Kind.STORED : RuleBinding.Kind.PROPOSED, property, null);
  }

  /** An action writes its input into the item as it came, so the rule meets what the input allows. */
  private static void checkSet(Map<String, Resource.Transition> transitions, String source, String property, Type expected,
      boolean optional) {
    new TreeMap<>(transitions).forEach((action, transition) -> {
      String name = transition.set().get(property);
      JsonNode schema = name == null || transition.input() == null ? null : transition.input().properties().get(name);
      if (schema == null) return; // Said elsewhere.
      String unfit = RuleFit.problem(schema, expected, transition.input().schema(), optional);
      require(unfit == null, "source '" + source + "': the action '" + action + "' sets it from the input '" + name + "', which " + unfit);
    });
  }

  private static void checkInput(Resource.Input input, Operation<?, ?> action, String source, String property, Type expected,
      boolean optional) {
    JsonNode schema = input == null ? null : input.properties().get(property);
    require(schema != null, "source '" + source + "': the action '" + action.segment() + "' takes no such input");
    require(!schema.path("readOnly").asBoolean() && (optional || input.required() && required(input.schema(), property)),
        "expected a " + (optional ? "writable" : "required") + " input of the action '" + action.segment() + "', got '" + source + "'");
    String unfit = RuleFit.problem(schema, expected, input.schema(), optional);
    require(unfit == null, "source '" + source + "' " + unfit);
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
