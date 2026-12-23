package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/** Replays the exploration in the interpreter and in separately compiled, generated Java. */
class RuleKernelTest {
  private static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS);
  private static final TypeReference<Map<String, Object>> FACTS = new TypeReference<>() {};
  private static final Path FIXTURES = Path.of("src/test/resources/rule-examples");
  private static final Path EXAMPLES = Path.of("../../example");
  private static final String PACKAGE = "generated.rules";
  @TempDir Path directory;

  @Test
  void explorationAndGeneratedRulesHaveTheSameSemantics() throws Exception {
    Map<String, Path> libraries = new LinkedHashMap<>();
    for (String name : List.of("rules", "credit", "renewal", "collections", "operations")) {
      libraries.put(name, FIXTURES.resolve(name + ".yaml"));
    }
    libraries.put("versions", FIXTURES.resolve("term_versions.yaml"));
    var variants = JSON.readTree(FIXTURES.resolve("variants.json").toFile());
    for (var variant : variants.properties()) {
      String text = Files.readString(libraries.get(variant.getValue().required("base").asText()))
          .replace("\r\n", "\n");
      for (var change : variant.getValue().required("changes")) {
        String find = change.required("find").asText();
        assertTrue(text.contains(find), variant.getKey());
        assertEquals(text.indexOf(find), text.lastIndexOf(find), variant.getKey());
        text = text.replace(find, change.required("replace").asText());
      }
      libraries.put(variant.getKey(), Files.writeString(directory.resolve(variant.getKey() + ".yaml"), text));
    }
    Map<String, Path> schemas = Map.of("shop", EXAMPLES.resolve("shop/openapi.yaml"),
        "library", EXAMPLES.resolve("library/openapi.yaml"),
        "billing", FIXTURES.resolve("invoices.openapi.yaml"));

    Map<String, Kernel.Plan> plans = new LinkedHashMap<>();
    Path sources = directory.resolve("sources");
    for (var library : libraries.entrySet()) {
      for (var rule : RuleCompiler.compile(library.getValue(), schemas).entrySet()) {
        String name = library.getKey() + "_" + rule.getKey();
        plans.put(name, rule.getValue());
        RuleSource.write(rule.getValue(), PACKAGE, name, sources);
      }
    }

    try (var generated = compile(sources)) {
      Map<String, Class<?>> classes = new LinkedHashMap<>();
      for (String name : plans.keySet()) classes.put(name, generated.loadClass(PACKAGE + "." + name));
      assertSame(ClassLoader.getPlatformClassLoader(), generated.getParent());
      assertThrows(ClassNotFoundException.class, () -> generated.loadClass(Kernel.class.getName()));

      int cases = 0;
      Map<String, JsonNode> collectionCases = new LinkedHashMap<>();
      for (String line : Files.readAllLines(FIXTURES.resolve("cases.jsonl"))) {
        JsonNode row = JSON.readTree(line);
        String library = row.required("library").asText();
        String name = library + "_" + row.required("rule").asText();
        Map<String, Object> facts = JSON.convertValue(row.required("facts"), FACTS);
        Object expected = JSON.convertValue(row.required("expected"), Object.class);
        check(plans.get(name), classes.get(name), facts, expected, name + " case " + cases);
        cases++;
        if (library.equals("collections") && !row.required("label").asText().equals("repeated collection")) {
          collectionCases.put(name, row);
        }
      }
      assertEquals(2784, cases);
      assertEquals(92, checkBatches(plans, classes, collectionCases));
      checkOperations(plans, classes);
      checkContractsAndBatches(plans, classes);
      System.out.println("Java interpreter and generated Java matched " + cases
          + " exploration cases and all 92 collection partitions.");
    }
  }

  private int checkBatches(Map<String, Kernel.Plan> plans, Map<String, Class<?>> classes,
                           Map<String, JsonNode> cases) throws Exception {
    int partitions = 0;
    for (var entry : cases.entrySet()) {
      String name = entry.getKey();
      Kernel.Plan plan = plans.get(name);
      assertTrue(plan.streamable(), name);
      Map<String, Object> facts = JSON.convertValue(entry.getValue().required("facts"), FACTS);
      String array = plan.inputs().entrySet().stream().filter(e -> e.getValue().kind() == Kernel.Kind.ARRAY)
          .findFirst().orElseThrow().getKey();
      List<?> rows = (List<?>) facts.get(array);
      Object expected = JSON.convertValue(entry.getValue().required("expected"), Object.class);
      for (int mask = 0; mask < 1 << (rows.size() - 1); mask++) {
        List<Map<String, Object>> pages = new ArrayList<>();
        int start = 0;
        for (int end = 1; end <= rows.size(); end++) {
          if (end == rows.size() || (mask & (1 << (end - 1))) != 0) {
            var page = new LinkedHashMap<>(facts);
            page.put(array, rows.subList(start, end));
            pages.add(page);
            start = end;
          }
        }
        assertEquals(expected, canonical(plan.batches(pages)), name);
        Object generated = classes.get(name).getMethod("batches", Iterable.class).invoke(null, pages);
        assertEquals(expected, canonical(generated), name);
        partitions++;
      }
      var empty = new LinkedHashMap<>(facts);
      empty.put(array, List.of());
      var pages = List.of(empty, facts, empty);
      assertEquals(expected, canonical(plan.batches(pages)), name);
      assertEquals(expected, canonical(classes.get(name).getMethod("batches", Iterable.class).invoke(null, pages)), name);
    }
    return partitions;
  }

  private static void checkOperations(Map<String, Kernel.Plan> plans, Map<String, Class<?>> classes) throws Exception {
    String prefix = "operations_";
    check(plans.get(prefix + "numbers"), classes.get(prefix + "numbers"), Map.of(),
        Map.ofEntries(Map.entry("decimal", number("0.3")), Map.entry("repeating", Map.of("$number", "1/3")),
            Map.entry("precision", number("12345678901234567890.123456789")), Map.entry("power", number("1")),
            Map.entry("halfUp", number("-1.01")), Map.entry("halfEven", number("-1")),
            Map.entry("finelyRounded", number("0.666666666666666667")), Map.entry("minusPower", number("-4")),
            Map.entry("comparison", true), Map.entry("lazyIf", number("7")),
            Map.entry("lazyAnd", false), Map.entry("lazyOr", true)), "operations");
    check(plans.get(prefix + "counted"), classes.get(prefix + "counted"), Map.of("n", 600), number("179700"), "fold");
    check(plans.get(prefix + "enumBranches"), classes.get(prefix + "enumBranches"),
        Map.of("left", "A", "right", "B", "chooseLeft", false), true, "second branch enumeration");
    check(plans.get(prefix + "enumBranches"), classes.get(prefix + "enumBranches"),
        Map.of("left", "A", "right", "B", "chooseLeft", true), false, "first branch enumeration");
    var invalidEnums = Map.of("left", "unknown", "right", "unknown", "chooseLeft", true);
    var invalidRuntime = assertThrows(IllegalArgumentException.class,
        () -> plans.get(prefix + "enumBranches").run(invalidEnums));
    var invalidGenerated = assertThrows(InvocationTargetException.class,
        () -> invoke(classes.get(prefix + "enumBranches"), invalidEnums));
    assertTrue(invalidRuntime.getMessage().startsWith("left:"));
    assertEquals(invalidRuntime.getMessage(), invalidGenerated.getCause().getMessage());
    for (var entry : Map.of("counted", List.of(Map.of("n", 601), Map.of("n", -1)),
        "domain", List.of(Map.of("n", 0), Map.of("n", "1"), Map.of()),
        "power", List.of(Map.of("base", 0, "exponent", 0), Map.of("base", 2, "exponent", 601),
            Map.of("base", 2, "exponent", new BigDecimal("0.5"))),
        "strictFailure", List.of(Map.of()), "badReturn", List.of(Map.of())).entrySet()) {
      for (Map<?, ?> raw : entry.getValue()) {
        @SuppressWarnings("unchecked") Map<String, Object> facts = (Map<String, Object>) raw;
        assertThrows(IllegalArgumentException.class, () -> plans.get(prefix + entry.getKey()).run(facts));
        var error = assertThrows(InvocationTargetException.class,
            () -> invoke(classes.get(prefix + entry.getKey()), facts));
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
      }
    }
    for (int i = -250; i <= 250; i++) {
      BigDecimal decimal = BigDecimal.valueOf(i, 3);
      for (var mode : List.of(RoundingMode.HALF_UP, RoundingMode.HALF_EVEN)) {
        String name = prefix + (mode == RoundingMode.HALF_UP ? "roundUp" : "roundEven");
        check(plans.get(name), classes.get(name), Map.of("x", decimal),
            number(decimal.setScale(2, mode).toPlainString()), name);
      }
    }
  }

  private static void checkContractsAndBatches(Map<String, Kernel.Plan> plans, Map<String, Class<?>> classes)
      throws Exception {
    var loan = Map.<String, Object>of("id", "a", "bookId", "b", "memberId", "m", "days", 14, "status", "active");
    for (var change : List.of(Map.of("days", 3651), Map.of("days", new BigDecimal("1.5")),
        Map.of("status", "unknown"), Map.of("unlisted", "field"))) {
      var bad = new LinkedHashMap<>(loan);
      bad.putAll(change);
      reject(plans.get("collections_loanCount"), classes.get("collections_loanCount"), Map.of("loans", List.of(bad)));
    }
    var missing = new LinkedHashMap<>(loan);
    missing.remove("id");
    reject(plans.get("collections_loanCount"), classes.get("collections_loanCount"), Map.of("loans", List.of(missing)));
    reject(plans.get("collections_invoiceSummary"), classes.get("collections_invoiceSummary"),
        Map.of("invoices", List.of(Map.of("status", "OPEN", "amount", -1))));
    reject(plans.get("versions_existingAgreement"), classes.get("versions_existingAgreement"), Map.of());
    reject(plans.get("rules_limitDuration"), classes.get("rules_limitDuration"), Map.of("months", 1, "extra", true));
    check(plans.get("collections_loanCount"), classes.get("collections_loanCount"),
        Map.of("loans", java.util.Collections.nCopies(601, loan)), number("601"), "array beyond numeric fold limit");

    Kernel.Plan activeDays = plans.get("collections_activeDays");
    Class<?> generated = classes.get("collections_activeDays");
    var first = Map.<String, Object>of("loans", List.of(loan), "member", Map.of("id", "m", "name", "Ada"));
    var changed = Map.<String, Object>of("loans", List.of(loan), "member", Map.of("id", "other", "name", "Ada"));
    for (var pages : List.of(List.of(first, changed), List.<Map<String, Object>>of())) {
      assertThrows(IllegalArgumentException.class, () -> activeDays.batches(pages));
      var error = assertThrows(InvocationTargetException.class,
          () -> generated.getMethod("batches", Iterable.class).invoke(null, pages));
      assertInstanceOf(IllegalArgumentException.class, error.getCause());
    }
    assertThrows(IllegalArgumentException.class, () -> plans.get("operations_counted").batches(List.of()));
    var error = assertThrows(InvocationTargetException.class, () ->
        classes.get("operations_counted").getMethod("batches", Iterable.class).invoke(null, List.of()));
    assertInstanceOf(IllegalArgumentException.class, error.getCause());
  }

  private static void reject(Kernel.Plan plan, Class<?> generated, Map<String, ?> facts) throws Exception {
    assertThrows(IllegalArgumentException.class, () -> plan.run(facts));
    var error = assertThrows(InvocationTargetException.class, () -> invoke(generated, facts));
    assertInstanceOf(IllegalArgumentException.class, error.getCause());
  }

  @Test
  void illTypedOrOpenExpressionsAreRejectedByTheCommonCompiler() throws Exception {
    for (String spec : List.of(
        "r: {inputs: {}, result: 1, result: 2}",
        "r: {inputs: {}, guard: 1, result: 1}",
        "r: {inputs: {}, result: missing}",
        "r: {inputs: {}, derive: [{x: y}, {y: 1}], result: x}",
        "r: {inputs: {}, result: 1 if true else 'invalid'}",
        "r: {inputs: {}, result: unknown(3)}",
        "r: {inputs: {}, result: round(1, 19, HALF_UP)}",
        "r: {inputs: {}, fold: 2, seed: true, step: acc + 1}",
        "r: {inputs: {s: [Draft, Requested]}, result: \"s == 'Drfat'\"}",
        "r: {inputs: {x: 'shop#/unknown'}, result: x}")) {
      Path file = Files.writeString(directory.resolve("invalid.yaml"), spec);
      assertThrows(IllegalArgumentException.class, () -> RuleCompiler.compile(file), spec);
    }
  }

  private URLClassLoader compile(Path sources) throws Exception {
    Path output = Files.createDirectory(directory.resolve("classes"));
    Path empty = Files.createDirectory(directory.resolve("empty-classpath"));
    var compiler = ToolProvider.getSystemJavaCompiler();
    StringWriter errors = new StringWriter();
    try (Stream<Path> files = Files.walk(sources); var manager = compiler.getStandardFileManager(null, null, null)) {
      var units = manager.getJavaFileObjectsFromPaths(files.filter(path -> path.toString().endsWith(".java")).toList());
      var options = List.of("--release", "21", "-classpath", empty.toString(), "-d", output.toString(), "-proc:none");
      assertTrue(compiler.getTask(errors, manager, null, options, null, units).call(), errors::toString);
    }
    return new URLClassLoader(new java.net.URL[]{output.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
  }

  private static Object number(String text) {
    return Map.of("$number", Kernel.number(text).toString());
  }

  private static void check(Kernel.Plan plan, Class<?> generated, Map<String, ?> facts,
                            Object expected, String label) throws Exception {
    assertEquals(expected, canonical(plan.run(facts)), "runtime: " + label);
    assertEquals(expected, canonical(invoke(generated, facts)), "generated: " + label);
  }

  private static Object invoke(Class<?> generated, Map<String, ?> facts) throws Exception {
    return generated.getMethod("run", Map.class).invoke(null, facts);
  }

  private static Object canonical(Object value) {
    if (value == null || value instanceof Boolean || value instanceof String) return value;
    if (value.getClass().getName().endsWith(".Kernel$Rational")) return Map.of("$number", value.toString());
    if (value instanceof List<?> list) return list.stream().map(RuleKernelTest::canonical).toList();
    if (value instanceof Map<?, ?> map) {
      Map<Object, Object> result = new LinkedHashMap<>();
      map.forEach((name, item) -> result.put(name, canonical(item)));
      return result;
    }
    throw new AssertionError("Unexpected rule value " + value.getClass());
  }
}
