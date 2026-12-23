package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Registry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Turns a weave file and its contracts into a Spring Boot application. What is generated lies in
 * src/generated and is replaced each time. The build file and the configuration are written only
 * once: from then on they belong to the application, as everything in src/main does.
 */
public final class Generator {
  private static final String MARK = "Generated from ";

  private Generator() {}

  public static void main(String[] args) throws IOException {
    if (args.length == 0 || args.length % 4 != 0 || !List.of("readable", "slim").contains(args[0])) {
      System.err.println("""
          Usage: Generator readable|slim weave.yaml package directory

          readable  a controller, a service and a repository for each resource, without any dependency on this project
          slim      an application on top of hexagon-spring-boot-starter

          Repeat the four arguments to generate several applications at once.""");
      throw new IllegalArgumentException("Expected: readable|slim weave.yaml package directory");
    }
    for (int i = 0; i < args.length; i += 4) {
      generate(args[i].equals("slim"), Path.of(args[i + 1]), args[i + 2], Path.of(args[i + 3]));
    }
  }

  public static void generate(boolean slim, Path weaveFile, String packageName, Path project) throws IOException {
    for (String part : packageName.split("\\.", -1)) {
      if (!Names.valid(part)) throw new IllegalArgumentException("'" + packageName + "' is not a package in Java");
    }
    Declarations declarations = Declarations.read(weaveFile);
    if (!declarations.parts().isEmpty()) declarations.problems().add("parts: generate each part on its own, the generator writes one application");
    if (declarations.contract()) declarations.problems().add("contract: a contract has no inside, so there is nothing to generate");
    if (!declarations.set().isEmpty()) declarations.problems().add("set: the generated code is configured by Spring, so it cannot keep this");
    if (!declarations.hide().isEmpty()) declarations.problems().add("hide: the generated code offers every call, so it cannot keep this");
    if (!slim && declarations.ui() != null) declarations.problems().add("ui: the readable code has no pages");
    if (!slim) {
      declarations.resources().values().stream().filter(resource -> resource.versioning().answered()).forEach(resource ->
          declarations.problems().add(resource.path() + ": the readable code has no ETag and no If-Match"));
      declarations.resources().values().stream()
          .filter(resource -> resource.operations().stream().anyMatch(operation -> !resource.access(operation).open()))
          .forEach(resource -> declarations.problems().add(resource.path() + ": the readable code does not check who may do what"));
    }
    List<String> problems = new ArrayList<>(declarations.problems());
    Map<String, String> files = new TreeMap<>();
    String application = Names.type(packageName.substring(packageName.lastIndexOf('.') + 1)) + "Application";
    String header = MARK + weaveFile.getFileName() + ". Do not edit: change the declarations and generate again.";
    if (problems.isEmpty()) {
      if (slim) {
        files.put(application + ".java", Source.file("// " + header + "\n", packageName, Map.of(), application(application)));
      } else {
        new ReadableCode(declarations, packageName, application, header, problems, project).write(files);
      }
    }
    if (!problems.isEmpty()) {
      throw new IllegalArgumentException(weaveFile + ":\n- " + String.join("\n- ", problems));
    }

    Path generated = project.resolve("src/generated");
    String folder = packageName.replace('.', '/') + "/";
    Map<Path, String> targets = new TreeMap<>();
    files.forEach((name, content) -> targets.put(
        generated.resolve(name.endsWith(".java") ? "java" : "resources").resolve(folder + name), content));
    // First look, then change: a run that cannot finish leaves everything as it was.
    for (Path target : targets.keySet()) {
      if (Files.exists(target) && !generated(target)) {
        throw new IOException(target + " exists, but was not generated. Nothing handwritten belongs into src/generated.");
      }
    }
    clean(generated);
    for (var target : targets.entrySet()) {
      Files.createDirectories(target.getKey().getParent());
      Files.writeString(target.getKey(), target.getValue());
    }
    Project build = new Project(declarations, slim, packageName, application);
    once(project.resolve("pom.xml"), build.pom());
    once(project.resolve("src/main/resources/application.yaml"),
        build.configuration(project.toAbsolutePath().normalize().relativize(weaveFile.toAbsolutePath().normalize())));
  }

  static String application(String name) {
    return """
        @SpringBootApplication
        public class %s {
          public static void main(String[] args) {
            SpringApplication.run(%s.class, args);
          }
        }
        """.formatted(name, name);
  }

  private static void once(Path file, String content) throws IOException {
    if (Files.exists(file)) return;
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  /** Removes what an earlier run has written, and only that. */
  private static void clean(Path directory) throws IOException {
    if (!Files.exists(directory)) return;
    try (Stream<Path> files = Files.walk(directory)) {
      for (Path file : files.filter(Files::isRegularFile).toList()) {
        if (generated(file)) Files.delete(file);
      }
    }
  }

  /** Reads bytes as they are, because a file that is not ours may contain anything. */
  private static boolean generated(Path file) throws IOException {
    try (Stream<String> lines = Files.lines(file, StandardCharsets.ISO_8859_1)) {
      return lines.findFirst().orElse("").matches("(//|--) " + MARK + ".*");
    }
  }

  static boolean sql(Declarations declarations) {
    return declarations.resources().values().stream().anyMatch(resource -> resource.delegates().driven().equals(Registry.SQL));
  }

  static boolean http(Declarations declarations) {
    return declarations.resources().values().stream().anyMatch(resource -> resource.http());
  }

  static boolean messages(Declarations declarations) {
    return declarations.resources().values().stream()
        .anyMatch(resource -> !resource.receive().isEmpty() || !resource.send().isEmpty());
  }
}
