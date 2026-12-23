package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.VersionedPlan;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Emits a checked version selector and a direct dispatch to the generated predicate versions. */
public final class VersionSource {
  private static final String MARK = "// Generated from a pinned version selector. Do not edit.\n";

  private VersionSource() {}

  /** The generated class has run(Map&lt;String, ?&gt;) and no Hexagon dependency. */
  public static void write(VersionedPlan plan, String packageName, String className, Path sourceRoot) throws IOException {
    RuleSource.validateNames(packageName, className);
    if (className.toLowerCase(Locale.ROOT).startsWith("rule_")) {
      throw new IllegalArgumentException("Version class name uses the reserved rule prefix: " + className);
    }
    Map<Path, String> sources = new LinkedHashMap<>();
    Map<String, Plan> dependencies = new LinkedHashMap<>(plan.versions());
    dependencies.put(plan.selector().name(), plan.selector());
    for (Plan rule : dependencies.values()) {
      for (var source : RuleSource.sources(rule, packageName, CompositionSource.ruleClass(rule.name()),
          sourceRoot, CompositionSource.SHARED_RULE_MARK).entrySet()) {
        CompositionSource.add(sources, source.getKey(), source.getValue());
      }
    }
    Path folder = sourceRoot.resolve(packageName.replace('.', '/'));
    CompositionSource.add(sources, folder.resolve(className + ".java"),
        Source.file(MARK, packageName, Map.of("Kernel", packageName + ".rulekernel"), body(plan, className)));
    CompositionSource.writeSources(sources);
  }

  static String body(VersionedPlan plan, String className) {
    StringBuilder code = new StringBuilder("public final class ").append(className).append(" {\n")
        .append("  private ").append(className).append("() {}\n")
        .append("  public static final String RELEASE = ").append(Names.string(plan.release())).append(";\n")
        .append("  private static final Map<String, Kernel.Type> INPUTS = ").append(RuleSource.types(plan.inputs()))
        .append(";\n")
        .append("  private static final Kernel.Type RETURNS = ").append(RuleSource.type(plan.returns())).append(";\n\n")
        .append("  public static Map<String, Object> run(Map<String, ?> facts) {\n")
        .append("    Map<String, Object> inputs = Kernel.bind(INPUTS, facts);\n")
        .append("    String version = (String) ").append(call(plan.selector())).append(";\n")
        .append("    boolean allowed = Kernel.bool(switch (version) {\n");
    plan.versions().forEach((name, predicate) -> code.append("      case ").append(Names.string(name))
        .append(" -> ").append(call(predicate)).append(";\n"));
    return code.append("      default -> throw new IllegalArgumentException(\"Unknown selected rule version: \" + version);\n")
        .append("    });\n")
        .append("    Map<String, Object> result = Kernel.record(\"version\", version, \"allowed\", allowed, \"release\", RELEASE, \"facts\", inputs);\n")
        .append("    RETURNS.validate(result);\n    return result;\n")
        .append("  }\n}\n").toString();
  }

  private static String call(Plan rule) {
    String arguments = rule.inputs().keySet().stream()
        .map(name -> Names.string(name) + ", inputs.get(" + Names.string(name) + ")")
        .collect(Collectors.joining(", ", "Kernel.record(", ")"));
    return CompositionSource.ruleClass(rule.name()) + ".run(" + arguments + ")";
  }
}
