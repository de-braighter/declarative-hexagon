package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static cloud.debraighter.hexagon.examples.GeneratedRules.*;
import static cloud.debraighter.hexagon.examples.RuleExampleData.*;

/** Replays the exploration in the interpreter and in separately compiled, generated Java. */
class RuleKernelTest {
  private static final String PACKAGE = "generated.rules";
  @TempDir Path directory;

  @Test
  void explorationAndGeneratedRulesHaveTheSameSemantics() throws Exception {
    Map<String, Path> libraries = libraries(directory);
    Map<String, Path> schemas = schemas();

    Map<String, Kernel.Plan> plans = new LinkedHashMap<>();
    Path sources = directory.resolve("sources");
    for (var library : libraries.entrySet()) {
      for (var rule : RuleCompiler.compile(library.getValue(), schemas).entrySet()) {
        String name = library.getKey() + "_" + rule.getKey();
        plans.put(name, rule.getValue());
        RuleSource.write(rule.getValue(), PACKAGE, name, sources);
      }
    }

    try (var generated = compile(sources, directory)) {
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
      assertEquals(1034, checkOperations(plans, classes));
      checkBatchRejections(plans, classes);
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
        String checkpoint = null;
        String generatedCheckpoint = null;
        for (var page : pages) {
          checkpoint = plan.advance(checkpoint, page);
          generatedCheckpoint = (String) classes.get(name).getMethod("advance", String.class, Map.class)
              .invoke(null, generatedCheckpoint, page);
          assertEquals(checkpoint, generatedCheckpoint, name + " exact checkpoint");
        }
        assertEquals(expected, canonical(plan.finishCheckpoint(checkpoint)), name);
        assertEquals(expected, canonical(classes.get(name).getMethod("finishCheckpoint", String.class)
            .invoke(null, checkpoint)), name);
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

  /** The checks of conformance/rules/checks.jsonl: a value, or invalid when the rule is evaluated. */
  private static int checkOperations(Map<String, Kernel.Plan> plans, Map<String, Class<?>> classes) throws Exception {
    int checks = 0;
    for (String line : Files.readAllLines(FIXTURES.resolve("checks.jsonl"))) {
      JsonNode row = JSON.readTree(line);
      String name = row.required("library").asText() + "_" + row.required("rule").asText();
      String label = row.required("label").asText();
      Map<String, Object> facts = JSON.convertValue(row.required("facts"), FACTS);
      if (row.has("invalid")) {
        assertEquals("evaluate", row.required("invalid").asText(), label);
        reject(plans.get(name), classes.get(name), facts);
      } else {
        check(plans.get(name), classes.get(name), facts, JSON.convertValue(row.required("expected"), Object.class), label);
      }
      checks++;
    }
    return checks;
  }

  private static void checkBatchRejections(Map<String, Kernel.Plan> plans, Map<String, Class<?>> classes)
      throws Exception {
    var loan = Map.<String, Object>of("id", "a", "bookId", "b", "memberId", "m", "days", 14, "status", "active");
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
    var runtime = assertThrows(IllegalArgumentException.class, () -> plan.run(facts));
    var error = assertThrows(InvocationTargetException.class, () -> invoke(generated, facts));
    assertInstanceOf(IllegalArgumentException.class, error.getCause());
    assertEquals(runtime.getMessage(), error.getCause().getMessage());
  }

  @Test
  void illTypedOrOpenExpressionsAreRejectedByTheCommonCompiler() throws Exception {
    int invalid = 0;
    for (String line : Files.readAllLines(FIXTURES.resolve("invalid.jsonl"))) {
      JsonNode row = JSON.readTree(line);
      assertEquals("compile", row.required("invalid").asText());
      Path file = Files.writeString(directory.resolve("invalid.yaml"), row.required("document").asText());
      assertThrows(IllegalArgumentException.class, () -> RuleCompiler.compile(file), row.required("label").asText());
      invalid++;
    }
    assertEquals(10, invalid);
  }

  private static void check(Kernel.Plan plan, Class<?> generated, Map<String, ?> facts,
                            Object expected, String label) throws Exception {
    // Compared as JSON text, so the order of a record's fields counts (L16).
    String text = JSON.writeValueAsString(expected);
    assertEquals(text, JSON.writeValueAsString(canonical(plan.run(facts))), "runtime: " + label);
    assertEquals(text, JSON.writeValueAsString(canonical(invoke(generated, facts))), "generated: " + label);
  }

}
