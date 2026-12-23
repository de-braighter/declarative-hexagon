package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.RuleComposition;
import cloud.debraighter.hexagon.rules.RuleOutput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Checked inputs, verdict and managed outputs shared by the weaver and code generator. */
public record RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
    String allow, Map<String, RuleOutput> outputs) {
  public enum Kind { PROPOSED, STORED, CONTEXT }

  /** A property of the proposal or stored item, or a fixed scalar fact from the weave file. */
  public record Source(Kind kind, String property, Object value) {
    Object read(ObjectNode proposal, ObjectNode stored) {
      return switch (kind) {
        case PROPOSED -> scalar(proposal == null ? null : proposal.path(property));
        case STORED -> scalar(stored == null ? null : stored.path(property));
        case CONTEXT -> value;
      };
    }
  }

  public RuleBinding {
    inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
    outputs = Collections.unmodifiableMap(new TreeMap<>(outputs == null ? Map.of() : outputs));
    if (allow == null && outputs.isEmpty()) allow = "$";
    if ((plan == null) == (composition == null)) {
      throw new IllegalArgumentException("Expected exactly one rule or composition");
    }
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
    return inputs.values().stream().anyMatch(source -> source.kind() == Kind.STORED);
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
    Map<String, Object> facts = new LinkedHashMap<>();
    try {
      inputs.forEach((argument, source) -> facts.put(argument, source.read(proposal, stored)));
      Object result = composition == null ? plan.run(facts) : composition.run(facts);
      if (allow != null && !Kernel.bool(RuleOutput.select(result, allow))) {
        throw Problem.ruleViolated("Rule '" + name + "' rejected the proposal");
      }
      ObjectNode values = JsonNodeFactory.instance.objectNode();
      outputs.forEach((property, output) -> values.set(property, outputNode(output.convert(result))));
      return values;
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException("Rule '" + name + "' could not be evaluated", error);
    }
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

  static Object scalar(JsonNode value) {
    if (value != null) {
      if (value.isNumber()) return value.decimalValue();
      if (value.isBoolean()) return value.booleanValue();
      if (value.isTextual()) return value.textValue();
    }
    throw new IllegalArgumentException("Missing or unsupported scalar rule input");
  }
}
