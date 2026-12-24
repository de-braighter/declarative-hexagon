package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.RuleComposition;
import cloud.debraighter.hexagon.rules.RuleOutput;
import cloud.debraighter.hexagon.rules.VersionedPlan;
import cloud.debraighter.hexagon.rules.JsonLogicProvider;
import cloud.debraighter.hexagon.rules.DecisionArchive;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Checked inputs, verdict and managed outputs shared by the weaver and code generator. */
public record RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
    VersionedPlan versioned, String allow, Map<String, RuleOutput> outputs, Path archive) {
  public enum Kind { PROPOSED, STORED, CONTEXT, JSON_LOGIC }

  /** A property of the proposal or stored item, which may be a list, or a fixed scalar fact from the weave file. */
  public record Source(Kind kind, String property, Object value, JsonLogicProvider provider, Map<String, Source> arguments) {
    public Source {
      arguments = Collections.unmodifiableMap(new TreeMap<>(arguments));
    }

    public Source(Kind kind, String property, Object value) {
      this(kind, property, value, null, Map.of());
    }

    Object read(ObjectNode proposal, ObjectNode stored) {
      return switch (kind) {
        case PROPOSED -> fact(proposal == null ? null : proposal.path(property));
        case STORED -> fact(stored == null ? null : stored.path(property));
        case CONTEXT -> value;
        case JSON_LOGIC -> {
          Map<String, Object> facts = new LinkedHashMap<>();
          arguments.forEach((name, source) -> facts.put(name, source.read(proposal, stored)));
          yield provider.run(facts);
        }
      };
    }

    boolean usesStored() {
      return kind == Kind.STORED || arguments.values().stream().anyMatch(Source::usesStored);
    }

    void proposedProperties(Set<String> properties) {
      if (kind == Kind.PROPOSED) properties.add(property);
      arguments.values().forEach(source -> source.proposedProperties(properties));
    }

    void storedProperties(Set<String> properties) {
      if (kind == Kind.STORED) properties.add(property);
      arguments.values().forEach(source -> source.storedProperties(properties));
    }

    String description() {
      if (kind != Kind.JSON_LOGIC) return kind.name().toLowerCase(java.util.Locale.ROOT) + "." + property;
      return "jsonLogic:" + provider.document() + " inputs:" + descriptions(arguments);
    }
  }

  public RuleBinding {
    inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
    outputs = Collections.unmodifiableMap(new TreeMap<>(outputs == null ? Map.of() : outputs));
    if (versioned != null) {
      if (allow != null && !allow.equals("allowed")) throw new IllegalArgumentException("Versioned binding requires allow: allowed");
      allow = "allowed";
    } else if (allow == null && outputs.isEmpty()) {
      allow = "$";
    }
    int selected = (plan == null ? 0 : 1) + (composition == null ? 0 : 1) + (versioned == null ? 0 : 1);
    if (selected != 1) {
      throw new IllegalArgumentException("Expected exactly one rule, composition or selector");
    }
    if (archive != null && versioned == null) throw new IllegalArgumentException("Only versioned decisions can be archived");
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
      VersionedPlan versioned, String allow, Map<String, RuleOutput> outputs) {
    this(name, inputs, plan, composition, versioned, allow, outputs, null);
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
      String allow, Map<String, RuleOutput> outputs) {
    this(name, inputs, plan, composition, null, allow, outputs);
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition) {
    this(name, inputs, plan, composition, "$", Map.of());
  }

  public RuleBinding(String name, Map<String, String> inputs, Plan plan) {
    this(name, proposed(inputs), plan, null);
  }

  private static Map<String, Source> proposed(Map<String, String> inputs) {
    Map<String, Source> sources = new LinkedHashMap<>();
    inputs.forEach((argument, property) -> sources.put(argument, new Source(Kind.PROPOSED, property, null)));
    return sources;
  }

  public boolean usesStored() {
    return inputs.values().stream().anyMatch(Source::usesStored);
  }

  public boolean usesJsonLogic() {
    return inputs.values().stream().anyMatch(source -> source.kind() == Kind.JSON_LOGIC);
  }

  /** The properties of the stored item that the rule reads. */
  Set<String> storedProperties() {
    Set<String> properties = new TreeSet<>();
    inputs.values().forEach(source -> source.storedProperties(properties));
    return properties;
  }

  /** The properties of the proposal that the rule reads. Any of them may be the reason of a rejection. */
  public Set<String> proposedProperties() {
    Set<String> properties = new TreeSet<>();
    inputs.values().forEach(source -> source.proposedProperties(properties));
    return Collections.unmodifiableSet(properties);
  }

  public Map<String, String> inputDescriptions() {
    return descriptions(inputs);
  }

  private static Map<String, String> descriptions(Map<String, Source> sources) {
    Map<String, String> descriptions = new TreeMap<>();
    sources.forEach((name, source) -> descriptions.put(name, source.description()));
    return descriptions;
  }

  public Map<String, String> outputPaths() {
    Map<String, String> paths = new TreeMap<>();
    outputs.forEach((name, output) -> paths.put(name, output.path()));
    return paths;
  }

  public boolean hasOutputs() {
    return !outputs.isEmpty();
  }

  /** A false predicate rejects the proposal. An evaluation failure stops the call. */
  ObjectNode apply(ObjectNode proposal) {
    return apply(proposal, null);
  }

  /** Evaluate the rule, check its verdict and project detached values for the write. */
  ObjectNode apply(ObjectNode proposal, ObjectNode stored) {
    return apply(proposal, stored, true);
  }

  /** Startup examples execute the same binding without recording an operational decision. */
  void check(ObjectNode proposal, ObjectNode stored, boolean expectedAllowed, ObjectNode expectedOutputs) {
    try {
      ObjectNode actual = apply(proposal, stored, false);
      if (!expectedAllowed) throw new IllegalArgumentException("expected a rejected proposal");
      if (!actual.properties().stream().map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet())
          .equals(expectedOutputs.properties().stream().map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()))) {
        throw new IllegalArgumentException("expected the mapped output fields " + outputs.keySet());
      }
      expectedOutputs.properties().forEach(field -> {
        if (!Kernel.value(scalar(actual.get(field.getKey()))).equals(Kernel.value(scalar(field.getValue())))) {
          throw new IllegalArgumentException("unexpected example output '" + field.getKey() + "'");
        }
      });
    } catch (Problem rejection) {
      if (rejection.status != 422 || expectedAllowed || !expectedOutputs.isEmpty()) {
        throw new IllegalArgumentException("expected an approved proposal with its outputs", rejection);
      }
    } catch (IllegalStateException failure) {
      throw new IllegalArgumentException("binding example could not be evaluated", failure);
    }
  }

  private ObjectNode apply(ObjectNode proposal, ObjectNode stored, boolean record) {
    Map<String, Object> facts = new LinkedHashMap<>();
    try {
      inputs.forEach((argument, source) -> facts.put(argument, source.read(proposal, stored)));
      Object result = evaluate(facts);
      if (archive != null) {
        String evidence = record
            ? DecisionArchive.at(archive).record(versioned.release(), versioned.documents(),
                name, facts, result, inputDescriptions(), allow, outputPaths())
            : DecisionArchive.identify(versioned.release(), versioned.documents(),
                name, facts, result, inputDescriptions(), allow, outputPaths());
        result = DecisionArchive.withEvidence(result, evidence);
      }
      if (allow != null && !Kernel.bool(RuleOutput.select(result, allow))) {
        String message = "Rule '" + name + "' rejected the proposal";
        throw new Problem(422, message,
            proposedProperties().stream().map(property -> new Problem.Error(property, message)).toList());
      }
      ObjectNode values = JsonNodeFactory.instance.objectNode();
      for (var output : outputs.entrySet()) {
        values.set(output.getKey(), outputNode(output.getValue().convert(result)));
      }
      return values;
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException("Rule '" + name + "' could not be evaluated", error);
    }
  }

  public Object evaluate(Map<String, ?> facts) {
    if (versioned != null) return versioned.run(facts);
    if (composition != null) return composition.run(facts);
    return plan.run(facts);
  }

  private static JsonNode outputNode(Object value) {
    return switch (value) {
      case Long integer -> JsonNodeFactory.instance.numberNode(integer.longValue());
      case BigDecimal number -> JsonNodeFactory.instance.numberNode(number);
      case String text -> JsonNodeFactory.instance.textNode(text);
      case Boolean bool -> JsonNodeFactory.instance.booleanNode(bool);
      default -> throw new IllegalArgumentException("Missing or unsupported scalar rule output");
    };
  }

  /** A fact as a rule takes it. A list or an object goes in as a whole. */
  static Object fact(JsonNode value) {
    return value != null && value.isContainerNode() ? inside(value) : scalar(value);
  }

  private static Object inside(JsonNode value) {
    if (value.isNull()) return null;
    if (value.isArray()) {
      List<Object> entries = new ArrayList<>();
      value.forEach(entry -> entries.add(inside(entry)));
      return entries;
    }
    if (!value.isObject()) return scalar(value);
    Map<String, Object> fields = new LinkedHashMap<>();
    value.properties().forEach(field -> fields.put(field.getKey(), inside(field.getValue())));
    return fields;
  }

  static Object scalar(JsonNode value) {
    if (value != null) {
      if (value.isNumber()) return value.decimalValue();
      if (value.isBoolean()) return value.booleanValue();
      if (value.isTextual()) return value.textValue();
    }
    throw new IllegalArgumentException("Missing or unsupported scalar rule input");
  }
}
