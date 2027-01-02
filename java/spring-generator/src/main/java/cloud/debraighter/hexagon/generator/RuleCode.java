package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.RuleBinding;
import cloud.debraighter.hexagon.rules.DecisionArchive;
import cloud.debraighter.hexagon.rules.Kernel;
import java.nio.file.Path;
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
    if (binding.versioned() != null) {
      addRule(classes, binding.versioned().selector());
      binding.versioned().versions().values().forEach(rule -> addRule(classes, rule));
      String name = className(binding);
      classes.put(name, VersionSource.body(binding.versioned(), name));
    } else if (binding.composition() == null) {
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
    if (binding.versioned() != null) return "Versioned_" + binding.name();
    return binding.composition() == null ? CompositionSource.ruleClass(binding.plan().name())
        : "Composition_" + binding.name();
  }

  static String write(String name, String type, RuleBinding binding, Map<String, Field> fields,
      Set<String> managed, boolean http, Path project) {
    String message = "Rule '" + binding.name() + "'";
    StringBuilder body = new StringBuilder("final class " + name + " {\n")
        .append("  private ").append(name).append("() {}\n\n");
    binding.inputs().forEach((argument, source) -> {
      if (source.kind() == RuleBinding.Kind.JSON_LOGIC) {
        var provider = source.provider();
        body.append("  private static final JsonLogicProvider provider_").append(argument)
            .append(" = new JsonLogicProvider(").append(documentLiteral(provider.document())).append(", ")
            .append(RuleSource.types(provider.inputs())).append(", ").append(RuleSource.type(provider.returns())).append(");\n");
      }
    });
    if (binding.archive() != null) {
      body.append("  private static final Map<String, String> RELEASE_DOCUMENTS = DecisionArchive.documents(DecisionArchive.class, ")
          .append(Names.string(archiveResource(binding))).append(", ")
          .append(Names.string(DecisionArchive.documentId(binding.versioned().documents()))).append(");\n");
    }
    body.append("  static ").append(binding.hasOutputs() ? type : "void").append(" check(").append(type).append(" proposal")
        .append(binding.usesStored() ? ", " + type + " stored" : "").append(") {\n")
        .append("    if (proposal == null) throw new IllegalStateException(")
        .append(Names.string(message + " needs a proposal")).append(");\n");
    if (binding.usesStored()) {
      body.append("    if (stored == null) throw new IllegalStateException(")
          .append(Names.string(message + " needs a stored item")).append(");\n");
    }
    body.append("    try {\n")
        .append("      Map<String, Object> facts = ").append(facts(binding, fields)).append(";\n")
        .append("      Object result = run(facts);\n");
    if (binding.archive() != null) {
      body.append("      String evidence = DecisionArchive.at(").append(archivePath(binding, project))
          .append(").record(").append(Names.string(binding.versioned().release()))
          .append(", RELEASE_DOCUMENTS, ").append(Names.string(binding.name())).append(", facts, result, ")
          .append(stringMap(binding.inputDescriptions())).append(", ").append(Names.string(binding.allow())).append(", ")
          .append(stringMap(binding.outputPaths())).append(");\n")
          .append("      result = DecisionArchive.withEvidence(result, evidence);\n");
    }
    if (binding.allow() != null) {
      String verdict = binding.allow().equals("$") ? "result" : "RuleOutput.select(result, " + Names.string(binding.allow()) + ")";
      body.append("      if (!Kernel.bool(").append(verdict).append(")) {\n")
          .append(rejection(binding.rejection(), binding, http))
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
      properties.addAll(binding.proposedProperties());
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

  private static String rejection(String message, RuleBinding binding, boolean http) {
    if (!http) return "        throw new IllegalStateException(" + Names.string(message) + ");\n";
    String created = "new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, " + Names.string(message) + ")";
    if (binding.rejected().isEmpty()) return "        throw " + created + ";\n";
    String errors = binding.rejected().stream()
        .map(property -> "Map.of(\"property\", " + Names.string(property) + ", \"message\", " + Names.string(message) + ")")
        .collect(Collectors.joining(",\n            "));
    return "        var rejection = " + created + ";\n"
        + "        rejection.getBody().setProperty(\"errors\", List.of(" + errors + "));\n"
        + "        throw rejection;\n";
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
    return arguments(binding.inputs(), fields);
  }

  private static String arguments(Map<String, RuleBinding.Source> inputs, Map<String, Field> fields) {
    return inputs.entrySet().stream().map(entry -> Names.string(entry.getKey()) + ", "
        + argument(entry.getKey(), entry.getValue(), fields)).collect(Collectors.joining(", ", "Kernel.record(", ")"));
  }

  private static String argument(String name, RuleBinding.Source input, Map<String, Field> fields) {
    return switch (input.kind()) {
      case PROPOSED -> property(fields.get(input.property()), "proposal");
      case STORED -> property(fields.get(input.property()), "stored");
      case INPUT -> throw new IllegalArgumentException("There is no code for a rule on an action");
      case ASKED -> throw new IllegalArgumentException("There is no code for a rule that asks other items");
      case FIRST -> throw new IllegalArgumentException("There is no code for a value that stands in for a missing one");
      case CONTEXT -> literal(input.value());
      case JSON_LOGIC -> "provider_" + name + ".run(" + arguments(input.arguments(), fields) + ")";
    };
  }

  static String archiveResource(RuleBinding binding) {
    return "archive-" + binding.versioned().release() + ".data";
  }

  private static String archivePath(RuleBinding binding, Path project) {
    try {
      return "java.nio.file.Path.of(" + Names.string(project.toAbsolutePath().normalize()
          .relativize(binding.archive()).toString().replace('\\', '/')) + ")";
    } catch (IllegalArgumentException differentRoot) {
      return "null";
    }
  }

  private static String stringMap(Map<String, String> map) {
    return map.entrySet().stream().map(entry -> "Map.entry(" + Names.string(entry.getKey()) + ", "
        + documentLiteral(entry.getValue()) + ")").collect(Collectors.joining(", ", "Map.ofEntries(", ")"));
  }

  private static String documentLiteral(String document) {
    if (document.length() <= 8000) return Names.string(document);
    return java.util.stream.IntStream.range(0, (document.length() + 7999) / 8000)
        .mapToObj(index -> Names.string(document.substring(index * 8000, Math.min(document.length(), (index + 1) * 8000))))
        .collect(Collectors.joining(", ", "String.join(\"\", ", ")"));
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
