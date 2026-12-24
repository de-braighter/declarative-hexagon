package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.rules.Kernel;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Generates a named, independently callable rule from the shared compiler's plan. */
public final class RuleSource {
  private static final String SOURCE = "/cloud/debraighter/hexagon/rules/";
  private static final String PACKAGE = "package cloud.debraighter.hexagon.rules;";
  private static final String MARK = "// Generated from rule plan. Do not edit.\n";

  private RuleSource() {}

  /**
   * Writes the rule and the portable kernel below a Java source root. Several rules may share it.
   * The generated rule exposes run(Map&lt;String, ?&gt;) and has no Hexagon artifact dependency.
   */
  public static void write(Kernel.Plan plan, String packageName, String className, Path sourceRoot) throws IOException {
    for (var source : sources(plan, packageName, className, sourceRoot, MARK).entrySet()) {
      writeGenerated(source.getKey(), source.getValue());
    }
  }

  /** Prepares the same rule sources for standalone generation and for a composition. */
  static Map<Path, String> sources(Kernel.Plan plan, String packageName, String className, Path sourceRoot, String header)
      throws IOException {
    validateNames(packageName, className);
    String helperPackage = packageName + ".rulekernel";
    Path folder = sourceRoot.resolve(packageName.replace('.', '/'));
    String body = body(plan, className);
    Map<Path, String> sources = new LinkedHashMap<>();
    sources.put(folder.resolve("rulekernel/Kernel.java"), helperSource(helperPackage, MARK));
    sources.put(folder.resolve("rulekernel/ExactValues.java"), helperSource("ExactValues", helperPackage, MARK));
    sources.put(folder.resolve(className + ".java"), Source.file(header, packageName,
        Map.of("Kernel", helperPackage, "ExactValues", helperPackage), body));
    return sources;
  }

  static void validateNames(String packageName, String className) {
    for (String part : packageName.split("\\.", -1)) {
      if (!Names.valid(part)) throw new IllegalArgumentException("Invalid package: " + packageName);
    }
    if (!Names.valid(className) || Source.knows(className)
        || Set.of("Kernel", "ExactValues", "RuleOutput", "Object", "String", "var", "yield", "record", "sealed", "permits").contains(className)) {
      throw new IllegalArgumentException("Invalid generated rule class: " + className);
    }
  }

  private static void writeGenerated(Path path, String source) throws IOException {
    if (Files.exists(path)) {
      String existing = Files.readString(path);
      if (existing.equals(source)) return;
      if (!existing.startsWith(MARK)) throw new IOException(path + " exists and was not generated");
    }
    Files.createDirectories(path.getParent());
    Files.writeString(path, source);
  }

  static String helperSource(String packageName, String header) throws IOException {
    return helperSource("Kernel", packageName, header);
  }

  static String helperSource(String helper, String packageName, String header) throws IOException {
    String path = SOURCE + helper + ".java";
    try (InputStream input = Kernel.class.getResourceAsStream(path)) {
      if (input == null) throw new IOException("Missing portable rule source " + path);
      String source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
      if (!source.contains(PACKAGE)) throw new IOException("Unexpected package in " + path);
      return header + source.replace(PACKAGE, "package " + packageName + ";");
    }
  }

  /** One independently callable rule class, used by both generators. */
  static String body(Kernel.Plan plan, String className) {
    return "public final class " + className + " {\n"
        + "  private " + className + "() {}\n\n" + method(plan) + "}\n";
  }

  /** A direct Java method, with the same typed contracts used by the interpreter. */
  static String method(Kernel.Plan plan) {
    return new RuleMethod(plan).write();
  }

  static String type(Kernel.Type type) {
    if (type == null) return "null";
    return "new Kernel.Type(Kernel.Kind." + type.kind().name() + ", " + type.nullable()
        + ", " + types(type.fields()) + ", " + strings("Set", type.required().stream().sorted().toList())
        + ", " + type(type.item()) + ", " + strings("List", type.choices())
        + ", " + nullable(type.minimum()) + ", " + nullable(type.maximum())
        + ", " + type.minLength() + ", " + type.maxLength() + ", " + type.additionalProperties()
        + ", " + type.streamable() + ")";
  }

  static String types(Map<String, Kernel.Type> types) {
    if (types.isEmpty()) return "Map.of()";
    // Explicit type arguments spare javac an inference over every field, which grows far faster than their count.
    return types.entrySet().stream().map(entry -> "Map.<String, Kernel.Type>entry(" + Names.string(entry.getKey()) + ", "
        + type(entry.getValue()) + ")").collect(Collectors.joining(", ", "Kernel.<Kernel.Type>orderedEntries(", ")"));
  }

  private static String strings(String collection, Iterable<String> strings) {
    StringBuilder code = new StringBuilder(collection + ".<String>of(");
    boolean first = true;
    for (String text : strings) {
      if (!first) code.append(", ");
      code.append(Names.string(text));
      first = false;
    }
    return code.append(")").toString();
  }

  private static String nullable(String text) {
    return text == null ? "null" : Names.string(text);
  }
}
