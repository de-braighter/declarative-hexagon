package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** A checked rule and its input sources, shared by the weaver and code generator. */
public record RuleBinding(String name, Map<String, String> inputs, Plan plan) {
  public RuleBinding {
    inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
  }

  /** A false predicate rejects the proposal. An evaluation failure stops the call. */
  void apply(ObjectNode proposal) {
    Map<String, Object> facts = new LinkedHashMap<>();
    inputs.forEach((argument, property) -> facts.put(argument, fact(proposal.path(property))));
    boolean allowed;
    try {
      allowed = Kernel.bool(plan.run(facts));
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException("Rule '" + name + "' could not be evaluated", error);
    }
    if (!allowed) {
      throw Problem.ruleViolated("Rule '" + name + "' rejected the proposal");
    }
  }

  private static Object fact(JsonNode value) {
    if (value.isNumber()) return value.decimalValue();
    if (value.isBoolean()) return value.booleanValue();
    if (value.isTextual()) return value.textValue();
    throw new IllegalStateException("Missing or unsupported proposed rule input");
  }
}
