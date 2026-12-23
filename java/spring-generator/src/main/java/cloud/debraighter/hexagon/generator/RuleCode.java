package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.RuleBinding;
import java.util.Map;
import java.util.stream.Collectors;

/** Writes a checked rule as a Java method in the resource package. */
final class RuleCode {
  private RuleCode() {}

  static String write(String name, String type, RuleBinding binding, Map<String, Field> fields, boolean http) {
    String message = "Rule '" + binding.name() + "'";
    StringBuilder body = new StringBuilder("final class " + name + " {\n")
        .append("  private ").append(name).append("() {}\n\n")
        .append("  static void check(").append(type).append(" proposal) {\n")
        .append("    if (proposal == null) throw new IllegalStateException(")
        .append(Names.string(message + " needs a proposal")).append(");\n")
        .append("    boolean allowed;\n")
        .append("    try {\n")
        .append("      allowed = Kernel.bool(run(").append(facts(binding, fields)).append("));\n")
        .append("    } catch (IllegalArgumentException error) {\n")
        .append("      throw new IllegalStateException(").append(Names.string(message + " could not be evaluated")).append(", error);\n")
        .append("    }\n")
        .append("    if (!allowed) {\n")
        .append("      throw new ").append(http ? "ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "
            : "IllegalStateException(").append(Names.string(message + " rejected the proposal")).append(");\n")
        .append("    }\n  }\n\n")
        .append(RuleSource.method(binding.plan()));
    return body.append("}\n").toString();
  }

  private static String facts(RuleBinding binding, Map<String, Field> fields) {
    return binding.inputs().entrySet().stream().map(entry -> {
      Field field = fields.get(entry.getValue());
      String source = "proposal." + field.name() + "()";
      if (field.enumeration()) source = "(" + source + " == null ? null : " + source + ".text())";
      return Names.string(entry.getKey()) + ", " + source;
    }).collect(Collectors.joining(", ", "Kernel.record(", ")"));
  }
}
