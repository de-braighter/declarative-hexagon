package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.rules.RuleComposition;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Emits direct calls to the independently generated rules of a checked composition. */
public final class CompositionSource {
  private static final String MARK = "// Generated from rule composition. Do not edit.\n";
  static final String SHARED_RULE_MARK = "// Generated for shared rule composition. Do not edit.\n";
  private static final String RULE_PREFIX = "Rule_";

  private CompositionSource() {}

  /**
   * Writes a composition with run(Map&lt;String, ?&gt;) and its reachable rule classes.
   * Compositions in the same package may share identical rule sources.
   * Generate different rule releases in separate packages or fresh source roots.
   */
  public static void write(RuleComposition composition, String packageName, String className, Path sourceRoot)
      throws IOException {
    RuleSource.validateNames(packageName, className);
    if (className.toLowerCase(Locale.ROOT).startsWith(RULE_PREFIX.toLowerCase(Locale.ROOT))) {
      throw new IllegalArgumentException("Composition class name uses the reserved rule prefix: " + className);
    }

    Map<Path, String> sources = new LinkedHashMap<>();
    for (var rule : composition.order()) {
      for (var source : RuleSource.sources(rule, packageName, ruleClass(rule.name()), sourceRoot, SHARED_RULE_MARK).entrySet()) {
        add(sources, source.getKey(), source.getValue());
      }
    }
    Path folder = sourceRoot.resolve(packageName.replace('.', '/'));
    String body = body(composition, className);
    add(sources, folder.resolve(className + ".java"),
        Source.file(MARK, packageName, Map.of("Kernel", packageName + ".rulekernel"), body));

    writeSources(sources);
  }

  static void writeSources(Map<Path, String> sources) throws IOException {
    // Reject a conflicting release before writing any new files.
    for (var source : sources.entrySet()) {
      checkExisting(source.getKey(), source.getValue());
    }
    for (var source : sources.entrySet()) {
      writeNew(source.getKey(), source.getValue());
    }
  }

  static String ruleClass(String name) {
    return RULE_PREFIX + name;
  }

  static void add(Map<Path, String> sources, Path path, String text) {
    // Case-only names are not portable across source-root file systems.
    for (Path other : sources.keySet()) {
      if (!path.equals(other) && path.toString().equalsIgnoreCase(other.toString())) {
        throw new IllegalArgumentException("Conflicting generated class names: " + path + " and " + other);
      }
    }
    String previous = sources.putIfAbsent(path, text);
    if (previous != null && !previous.equals(text)) {
      throw new IllegalArgumentException("Conflicting generated class: " + path);
    }
  }

  private static void checkExisting(Path path, String source) throws IOException {
    if (Files.isDirectory(path.getParent())) {
      String name = path.getFileName().toString();
      try (var siblings = Files.list(path.getParent())) {
        if (siblings.map(sibling -> sibling.getFileName().toString())
            .anyMatch(sibling -> sibling.equalsIgnoreCase(name) && !sibling.equals(name))) {
          throw new IOException(path + " conflicts with the spelling of an existing generated class.");
        }
      }
    }
    if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)
        && (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !Files.readString(path).equals(source))) {
      throw new IOException(path + " conflicts with the composition. Use a separate package or source root.");
    }
  }

  /** A failed write leaves earlier complete sources reusable on the next attempt. */
  private static void writeNew(Path path, String source) throws IOException {
    if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
      checkExisting(path, source);
      return;
    }
    Files.createDirectories(path.getParent());
    Path temporary = Files.createTempFile(path.getParent(), ".composition-", ".tmp");
    try {
      Files.writeString(temporary, source);
      try {
        Files.move(temporary, path);
      } catch (FileAlreadyExistsException existing) {
        checkExisting(path, source);
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  static String body(RuleComposition composition, String className) {
    return "public final class " + className + " {\n"
        + "  private " + className + "() {}\n\n" + method(composition) + "}\n";
  }

  private static String method(RuleComposition composition) {
    StringBuilder code = new StringBuilder()
        .append("  private static final Map<String, Kernel.Type> INPUTS = ")
        .append(RuleSource.types(composition.inputs())).append(";\n\n")
        .append("  public static Object run(Map<String, ?> facts) {\n")
        .append("    Map<String, Object> inputs = Kernel.bind(INPUTS, facts);\n");
    Map<String, String> values = new LinkedHashMap<>();
    composition.inputs().keySet().forEach(name -> values.put(name, "inputs.get(" + Names.string(name) + ")"));

    for (var rule : composition.order()) {
      String result = "v" + values.size() + "_" + rule.name();
      String arguments = rule.inputs().keySet().stream()
          .map(name -> Names.string(name) + ", " + values.get(name))
          .collect(Collectors.joining(", ", "Kernel.record(", ")"));
      code.append("    Object ").append(result).append(" = ").append(ruleClass(rule.name()))
          .append(".run(").append(arguments).append(");\n");
      values.put(rule.name(), result);
    }
    return code.append("    return ").append(values.get(composition.root())).append(";\n  }\n").toString();
  }
}
