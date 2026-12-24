package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.Kernel;
import java.io.StringWriter;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Execute generated rules without any dependency on the current project's Java classes. */
final class GeneratedRules {
  private static final long JAVAC_STACK_BYTES = 512L * 1024 * 1024;

  private GeneratedRules() {}

  static URLClassLoader compile(Path sources, Path directory) throws Exception {
    Path output = Files.createDirectory(directory.resolve("classes"));
    Path empty = Files.createDirectory(directory.resolve("empty-classpath"));
    var compiler = ToolProvider.getSystemJavaCompiler();
    StringWriter errors = new StringWriter();
    try (Stream<Path> files = Files.walk(sources); var manager = compiler.getStandardFileManager(null, null, null)) {
      var units = manager.getJavaFileObjectsFromPaths(files.filter(path -> path.toString().endsWith(".java")).toList());
      var options = List.of("--release", "21", "-classpath", empty.toString(), "-d", output.toString(), "-proc:none");
      var task = compiler.getTask(errors, manager, null, options, null, units);
      // A rule of depth 200 nests its generated code 200 calls deep, which javac attributes recursively; a thread of
      // its own with a large stack compiles it, as a build of a generated application must (BOUNDS.md, finding F4).
      boolean[] compiled = new boolean[1];
      Thread thread = new Thread(null, () -> compiled[0] = task.call(), "javac", JAVAC_STACK_BYTES);
      thread.start();
      thread.join();
      assertTrue(compiled[0], errors::toString);
    }
    return new URLClassLoader(new java.net.URL[]{output.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
  }

  static Object number(String text) {
    return Map.of("$number", Kernel.number(text).toString());
  }

  static Object invoke(Class<?> generated, Map<String, ?> facts) throws Exception {
    return generated.getMethod("run", Map.class).invoke(null, facts);
  }

  /** The interpreter and generated class loader own different Rational classes. */
  static Object canonical(Object value) {
    if (value == null || value instanceof Boolean || value instanceof String) return value;
    if (value.getClass().getName().endsWith(".Kernel$Rational")) return Map.of("$number", value.toString());
    if (value instanceof List<?> list) return list.stream().map(GeneratedRules::canonical).toList();
    if (value instanceof Map<?, ?> map) {
      Map<Object, Object> result = new LinkedHashMap<>();
      map.forEach((name, item) -> result.put(name, canonical(item)));
      return result;
    }
    throw new AssertionError("Unexpected rule value " + value.getClass());
  }
}
