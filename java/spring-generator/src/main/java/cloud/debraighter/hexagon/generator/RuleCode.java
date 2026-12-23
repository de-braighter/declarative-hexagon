package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.RuleBinding;
import cloud.debraighter.hexagon.rules.Kernel;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Writes a hook for a checked rule or composition and its shared rule classes. */
final class RuleCode {
  private RuleCode() {}

  static Map<String, String> sharedClasses(RuleBinding binding) {
    Map<String, String> classes = new LinkedHashMap<>();
    if (binding.composition() == null) {
      addRule(classes, binding.plan());
    } else {
      binding.composition().order().forEach(rule -> addRule(classes, rule));
      String name = className(binding);
      classes.put(name, CompositionSource.body(binding.composition(), name));
    }
    return classes;
  }

  private static void addRule(Map<String, String> classes, Kernel.Plan rule) {
    String name = CompositionSource.ruleClass(rule.name());
    classes.put(name, RuleSource.body(rule, name));
  }

  private static String className(RuleBinding binding) {
    return binding.composition() == null ? CompositionSource.ruleClass(binding.plan().name())
        : "Composition_" + binding.name();
  }

  static String write(String name, String type, RuleBinding binding, Map<String, Field> fields,
      Set<String> managed, boolean http) {
    String message = "Rule '" + binding.name() + "'";
    StringBuilder body = new StringBuilder("final class " + name + " {\n")
        .append("  private ").append(name).append("() {}\n\n")
        .append("  static ").append(binding.hasOutputs() ? type : "void").append(" check(").append(type).append(" proposal")
        .append(binding.usesStored() ? ", " + type + " stored" : "").append(") {\n")
        .append("    if (proposal == null) throw new IllegalStateException(")
        .append(Names.string(message + " needs a proposal")).append(");\n");
    if (binding.usesStored()) {
      body.append("    if (stored == null) throw new IllegalStateException(")
          .append(Names.string(message + " needs a stored item")).append(");\n");
    }
    body.append("    try {\n")
        .append("      Object result = run(").append(facts(binding, fields)).append(");\n");
    if (binding.allow() != null) {
      String verdict = binding.allow().equals("$") ? "result" : "RuleOutput.select(result, " + Names.string(binding.allow()) + ")";
      body.append("      if (!Kernel.bool(").append(verdict).append(")) {\n")
          .append("        throw new ").append(http ? "ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "
              : "IllegalStateException(").append(Names.string(message + " rejected the proposal")).append(");\n")
          .append("      }\n");
    }
    if (binding.hasOutputs()) {
      body.append("      return new ").append(type).append("(\n          ")
          .append(fields.values().stream().map(field -> projected(binding, field))
              .collect(Collectors.joining(",\n          "))).append(");\n");
    }
    body.append("    } catch (IllegalArgumentException error) {\n")
        .append("      throw new IllegalStateException(").append(Names.string(message + " could not be evaluated")).append(", error);\n")
        .append("    }\n  }\n");
    if (binding.usesStored() || !managed.isEmpty()) {
      var properties = new LinkedHashSet<String>(managed);
      properties.add("id");
      binding.inputs().values().stream().filter(source -> source.kind() == RuleBinding.Kind.PROPOSED)
          .map(RuleBinding.Source::property).forEach(properties::add);
      body.append(approval("ensureApproved", type, properties, fields, http));
    }
    body.append("\n  public static Object run(Map<String, ?> facts) {\n    return ")
        .append(className(binding)).append(".run(facts);\n  }\n");
    if (binding.plan() != null) {
      body.append("\n  public static Object batches(Iterable<? extends Map<String, ?>> pages) {\n    return ")
          .append(className(binding)).append(".batches(pages);\n  }\n");
    }
    return body.append("}\n").toString();
  }

  private static String projected(RuleBinding binding, Field field) {
    var output = binding.outputs().get(field.name());
    if (output == null) return "proposal." + field.name() + "()";
    String conversion = "new RuleOutput(" + Names.string(output.path()) + ", "
        + RuleSource.type(output.target()) + ").convert(result)";
    return field.enumeration() ? field.type() + ".of((String) " + conversion + ")"
        : "(" + field.type() + ") " + conversion;
  }

  static String approval(String method, String type, Set<String> properties, Map<String, Field> fields, boolean http) {
    String changed = properties.stream().sorted()
        .map(property -> {
          Field field = fields.get(property);
          return "!Objects.equals(Kernel.value(" + property(field, "approved") + "), Kernel.value("
              + property(field, "proposal") + "))";
        }).collect(Collectors.joining("\n        || "));
    return "\n  static void " + method + "(" + type + " approved, " + type + " proposal) {\n"
        + "    if (proposal == null || " + changed + ") {\n"
        + "      throw new " + (http ? "ResponseStatusException(HttpStatus.CONFLICT, " : "IllegalStateException(")
        + "\"The proposal changed after rule approval\");\n    }\n  }\n";
  }

  private static String facts(RuleBinding binding, Map<String, Field> fields) {
    return binding.inputs().entrySet().stream().map(entry -> {
      var input = entry.getValue();
      String source = switch (input.kind()) {
        case PROPOSED -> property(fields.get(input.property()), "proposal");
        case STORED -> property(fields.get(input.property()), "stored");
        case CONTEXT -> literal(input.value());
      };
      return Names.string(entry.getKey()) + ", " + source;
    }).collect(Collectors.joining(", ", "Kernel.record(", ")"));
  }

  private static String property(Field field, String item) {
    String source = item + "." + field.name() + "()";
    return field.enumeration() ? "(" + source + " == null ? null : " + source + ".text())" : source;
  }

  private static String literal(Object value) {
    if (value instanceof String text) return Names.string(text);
    if (value instanceof Boolean bool) return bool.toString();
    if (value instanceof Number number) return "Kernel.number(" + Names.string(number.toString()) + ")";
    throw new IllegalArgumentException("Unsupported rule context value: " + value);
  }
}
