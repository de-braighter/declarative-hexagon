package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** A checked rule with its input sources, shared by the weaver and code generator. */
public record RuleBinding(
    String name, Map<String, String> inputs, Comparison guard, Comparison result) {
  public RuleBinding {
    inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
  }

  public sealed interface Operand permits Input, Literal {}

  public record Input(String name) implements Operand {}

  public record Literal(long value) implements Operand {}

  public enum Operator { LT, LE, EQ, NE, GE, GT }

  public record Comparison(Operand left, Operator operator, Operand right) {
    boolean evaluate(Map<String, Long> values) {
      long a = value(left, values);
      long b = value(right, values);
      return switch (operator) {
        case LT -> a < b;
        case LE -> a <= b;
        case EQ -> a == b;
        case NE -> a != b;
        case GE -> a >= b;
        case GT -> a > b;
      };
    }

    private static long value(Operand operand, Map<String, Long> values) {
      return switch (operand) {
        case Input input -> values.get(input.name());
        case Literal literal -> literal.value();
      };
    }
  }

  /** A false predicate rejects the proposal. A failed evaluation is a technical failure. */
  void apply(ObjectNode proposal) {
    Map<String, Long> values = new TreeMap<>();
    inputs.forEach((argument, property) -> values.put(argument, integer(proposal, argument, property)));
    if (guard != null && !guard.evaluate(values)) {
      throw new IllegalStateException("Rule '" + name + "' is outside its domain");
    }
    if (!result.evaluate(values)) {
      throw Problem.ruleViolated("Rule '" + name + "' rejected the proposal");
    }
  }

  private long integer(ObjectNode proposal, String argument, String property) {
    var value = proposal.path(property);
    if (value.isNumber()) {
      try {
        return value.decimalValue().longValueExact();
      } catch (ArithmeticException | NumberFormatException error) {
        throw missingInteger(argument, error);
      }
    }
    throw missingInteger(argument, null);
  }

  private IllegalStateException missingInteger(String argument, RuntimeException cause) {
    return new IllegalStateException("Rule '" + name + "' needs an integer for '" + argument + "'", cause);
  }
}
