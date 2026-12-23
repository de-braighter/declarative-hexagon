package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.RuleComposition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** A checked rule and its input sources, shared by the weaver and code generator. */
public record RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition) {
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
    if ((plan == null) == (composition == null)) {
      throw new IllegalArgumentException("Expected exactly one rule or composition");
    }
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

  /** A false predicate rejects the proposal. An evaluation failure stops the call. */
  void apply(ObjectNode proposal) {
    apply(proposal, null);
  }

  /** Evaluate a complete rule or composition with its checked input sources. */
  void apply(ObjectNode proposal, ObjectNode stored) {
    Map<String, Object> facts = new LinkedHashMap<>();
    boolean allowed;
    try {
      inputs.forEach((argument, source) -> facts.put(argument, source.read(proposal, stored)));
      allowed = Kernel.bool(composition == null ? plan.run(facts) : composition.run(facts));
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException("Rule '" + name + "' could not be evaluated", error);
    }
    if (!allowed) {
      String message = "Rule '" + name + "' rejected the proposal";
      throw new Problem(422, message,
          proposedProperties().stream().map(property -> new Problem.Error(property, message)).toList());
    }
  }

  /** The properties of the proposal that the rule reads. Any of them may be the reason of a rejection. */
  public Set<String> proposedProperties() {
    return inputs.values().stream().filter(source -> source.kind() == Kind.PROPOSED).map(Source::property)
        .collect(Collectors.toCollection(TreeSet::new));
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
