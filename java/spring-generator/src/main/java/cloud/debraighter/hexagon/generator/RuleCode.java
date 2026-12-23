package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.RuleBinding;

/** Writes a checked rule as a Java method in the resource package. */
final class RuleCode {
  private RuleCode() {}

  static String write(String name, String type, RuleBinding binding, boolean http) {
    String message = "Rule '" + binding.name() + "'";
    StringBuilder body = new StringBuilder("final class " + name + " {\n")
        .append("  private ").append(name).append("() {}\n\n")
        .append("  static void check(").append(type).append(" proposal) {\n");

    binding.inputs().forEach((argument, field) ->
        body.append("    if (proposal == null || proposal.").append(field).append("() == null) {\n")
            .append("      throw new IllegalStateException(")
            .append(Names.string(message + " needs an integer for '" + argument + "'"))
            .append(");\n    }\n"));
    if (binding.guard() != null) {
      check(body, binding.guard(), binding, "IllegalStateException(", message + " is outside its domain");
    }
    check(body, binding.result(), binding, http
        ? "ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "
        : "IllegalStateException(", message + " rejected the proposal");
    return body.append("  }\n}\n").toString();
  }

  private static void check(StringBuilder body, RuleBinding.Comparison comparison,
                            RuleBinding binding, String exception, String message) {
    body.append("    if (!(").append(expression(comparison, binding)).append(")) {\n")
        .append("      throw new ").append(exception).append(Names.string(message)).append(");\n    }\n");
  }

  private static String expression(RuleBinding.Comparison comparison, RuleBinding binding) {
    String operator = switch (comparison.operator()) {
      case LT -> "<";
      case LE -> "<=";
      case EQ -> "==";
      case GE -> ">=";
      case GT -> ">";
      case NE -> "!=";
    };
    return operand(comparison.left(), binding) + " " + operator + " " + operand(comparison.right(), binding);
  }

  private static String operand(RuleBinding.Operand operand, RuleBinding binding) {
    return switch (operand) {
      case RuleBinding.Input input -> "proposal." + binding.inputs().get(input.name()) + "().longValue()";
      case RuleBinding.Literal literal -> literal.value() == Long.MIN_VALUE ? "Long.MIN_VALUE" : literal.value() + "L";
    };
  }
}
