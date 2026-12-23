package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.RuleBinding;
import cloud.debraighter.hexagon.rules.Kernel;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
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

  static String write(String name, String type, RuleBinding binding, Map<String, Field> fields, boolean http) {
    String message = "Rule '" + binding.name() + "'";
    StringBuilder body = new StringBuilder("final class " + name + " {\n")
        .append("  private ").append(name).append("() {}\n\n")
        .append("  static void check(").append(type).append(" proposal")
        .append(binding.usesStored() ? ", " + type + " stored" : "").append(") {\n")
        .append("    if (proposal == null) throw new IllegalStateException(")
        .append(Names.string(message + " needs a proposal")).append(");\n");
    if (binding.usesStored()) {
      body.append("    if (stored == null) throw new IllegalStateException(")
          .append(Names.string(message + " needs a stored item")).append(");\n");
    }
    body
        .append("    boolean allowed;\n")
        .append("    try {\n")
        .append("      allowed = Kernel.bool(run(").append(facts(binding, fields)).append("));\n")
        .append("    } catch (IllegalArgumentException error) {\n")
        .append("      throw new IllegalStateException(").append(Names.string(message + " could not be evaluated")).append(", error);\n")
        .append("    }\n")
        .append("    if (!allowed) {\n")
        .append(rejection(message + " rejected the proposal", binding, http))
        .append("    }\n  }\n");
    if (binding.usesStored()) {
      body.append(approval(type, binding, fields, http));
    }
    body.append("\n  public static Object run(Map<String, ?> facts) {\n    return ")
        .append(className(binding)).append(".run(facts);\n  }\n");
    if (binding.plan() != null) {
      body.append("\n  public static Object batches(Iterable<? extends Map<String, ?>> pages) {\n    return ")
          .append(className(binding)).append(".batches(pages);\n  }\n");
    }
    return body.append("}\n").toString();
  }

  private static String rejection(String message, RuleBinding binding, boolean http) {
    if (!http) return "      throw new IllegalStateException(" + Names.string(message) + ");\n";
    String created = "new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, " + Names.string(message) + ")";
    if (binding.proposedProperties().isEmpty()) return "      throw " + created + ";\n";
    String errors = binding.proposedProperties().stream()
        .map(property -> "Map.of(\"property\", " + Names.string(property) + ", \"message\", " + Names.string(message) + ")")
        .collect(Collectors.joining(",\n          "));
    return "      var rejection = " + created + ";\n"
        + "      rejection.getBody().setProperty(\"errors\", List.of(" + errors + "));\n"
        + "      throw rejection;\n";
  }

  private static String approval(String type, RuleBinding binding, Map<String, Field> fields, boolean http) {
    var properties = new LinkedHashSet<String>();
    properties.add("id");
    binding.inputs().values().stream().filter(source -> source.kind() == RuleBinding.Kind.PROPOSED)
        .map(RuleBinding.Source::property).forEach(properties::add);
    String changed = properties.stream()
        .map(property -> {
          Field field = fields.get(property);
          return "!Objects.equals(Kernel.value(" + property(field, "approved") + "), Kernel.value("
              + property(field, "proposal") + "))";
        }).collect(Collectors.joining("\n        || "));
    return "\n  static void ensureApproved(" + type + " approved, " + type + " proposal) {\n"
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
