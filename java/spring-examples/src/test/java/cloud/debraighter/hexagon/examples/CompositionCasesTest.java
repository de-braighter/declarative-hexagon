package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.CompositionSource;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.rules.RuleComposition;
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

import static cloud.debraighter.hexagon.examples.GeneratedRules.*;
import static cloud.debraighter.hexagon.examples.RuleExampleData.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The shared cases of compositions of COMPOSITIONS.md, which Node answers too, on both Java paths. */
class CompositionCasesTest {
  private static final int GENERATED_COMPOSITIONS = 2344;
  private static final int TYPE_COMPOSITIONS = 20;
  private static final int BOUND_COMPOSITIONS = 5;
  private static final int RENEWAL_COMPOSITIONS = 5760;
  private static final String COMPILE_REFUSED = "invalid at compile";
  /** The longest time one answer may take, as LAWS.md 3.3 bounds a decision; a slower answer is a difference. */
  private static final long MAX_NANOSECONDS_PER_ANSWER = 2_000_000_000L;
  @TempDir Path directory;

  /**
   * A line with its linked composition and the class generated for it, or the refusal of compile. A refusal of the
   * generator alone is the answer of the generated path, so it differs from the interpreter's answer.
   */
  private record Line(JsonNode row, RuleComposition composition, String className, String refusal,
      String generatorRefusal) {}

  @Test
  void bothPathsAnswerTheGeneratedCompositions() throws Exception {
    answerOwnLines("compositions.jsonl", GENERATED_COMPOSITIONS);
  }

  @Test
  void bothPathsAnswerTheTypesOfLinksAsTheInterpreterWroteThem() throws Exception {
    answerOwnLines("composition-types.jsonl", TYPE_COMPOSITIONS);
  }

  @Test
  void bothPathsAnswerTheBoundOfReachedRules() throws Exception {
    answerOwnLines("composition-bounds.jsonl", BOUND_COMPOSITIONS);
  }

  private void answerOwnLines(String file, int count) throws Exception {
    List<String> lines = Files.readAllLines(FIXTURES.resolve(file));
    assertEquals(count, lines.size());
    Path sources = Files.createDirectories(directory.resolve("sources"));
    List<Line> cases = new ArrayList<>();
    for (String text : lines) cases.add(ownLineOf(JSON.readTree(text), sources));
    assertEquals(List.of(), differencesOf(cases, sources), "differences");
  }

  @Test
  void bothPathsAnswerTheRenewalCompositionsAsJavaWroteThem() throws Exception {
    List<String> lines = Files.readAllLines(FIXTURES.resolve("composition-renewal.jsonl"));
    assertEquals(RENEWAL_COMPOSITIONS, lines.size());
    Path sources = Files.createDirectories(directory.resolve("sources"));
    var paths = libraries(directory);
    Map<String, Map<String, Line>> linked = new LinkedHashMap<>();
    for (String policy : List.of("renewal", "renewal15", "renewal20")) {
      var graphs = RuleComposition.compile(Path.of("../../example/renewal/compositions.yaml"),
          RuleCompiler.compile(paths.get(policy), schemas()));
      Map<String, Line> byName = new LinkedHashMap<>();
      for (var graph : graphs.entrySet()) {
        String packageName = "generated.renewal." + policy;
        CompositionSource.write(graph.getValue(), packageName, "C_" + graph.getKey(), sources);
        byName.put(graph.getKey(), new Line(null, graph.getValue(), packageName + ".C_" + graph.getKey(), null, null));
      }
      linked.put(policy, byName);
    }
    List<Line> cases = new ArrayList<>();
    for (String text : lines) {
      JsonNode row = JSON.readTree(text);
      Line graph = linked.get(row.required("library").asText()).get(row.required("composition").asText());
      cases.add(new Line(row, graph.composition(), graph.className(), null, null));
    }
    assertEquals(List.of(), differencesOf(cases, sources), "differences");
  }

  private Line ownLineOf(JsonNode row, Path sources) throws Exception {
    String id = row.required("id").asText();
    Path own = Files.createDirectories(directory.resolve("documents").resolve(id));
    Map<String, Path> schemas = new LinkedHashMap<>();
    if (row.has("schemas")) {
      for (var entry : row.required("schemas").properties()) {
        schemas.put(entry.getKey(), Files.writeString(own.resolve(entry.getKey() + ".yaml"), entry.getValue().asText()));
      }
    }
    try {
      var library = RuleCompiler.compile(Files.writeString(own.resolve("rules.yaml"), row.required("rules").asText()),
          schemas);
      var graphs = RuleComposition.compile(Files.writeString(own.resolve("compositions.yaml"),
          row.required("compositions").asText()), library);
      var composition = graphs.get(row.required("composition").asText());
      String packageName = "generated.compositions." + id;
      try {
        CompositionSource.write(composition, packageName, "Composition", sources);
      } catch (IllegalArgumentException refused) {
        return new Line(row, composition, null, null, "refused by the generator: " + refused.getMessage());
      }
      return new Line(row, composition, packageName + ".Composition", null, null);
    } catch (IllegalArgumentException refused) {
      return new Line(row, null, null, COMPILE_REFUSED, null);
    }
  }

  private List<String> differencesOf(List<Line> cases, Path sources) throws Exception {
    List<String> differences = new ArrayList<>();
    try (var loader = compile(sources, directory)) {
      for (Line line : cases) {
        String expected = line.row().has("invalid") ? "invalid at " + line.row().required("invalid").asText()
            : JSON.writeValueAsString(line.row().required("expected"));
        Map<String, Object> facts = JSON.convertValue(line.row().required("facts"), FACTS);
        String interpreted = line.refusal() != null ? line.refusal() : answerOf(() -> line.composition().run(facts));
        String generated = line.refusal() != null ? line.refusal()
            : line.generatorRefusal() != null ? line.generatorRefusal()
            : answerOf(() -> loader.loadClass(line.className()).getMethod("run", Map.class).invoke(null, facts));
        String id = line.row().required("id").asText();
        if (!expected.equals(interpreted)) differences.add(id + " interpreter: expected " + expected + ", answered " + interpreted);
        if (!expected.equals(generated)) differences.add(id + " generated: expected " + expected + ", answered " + generated);
      }
    }
    return differences;
  }

  private interface Call { Object value() throws Exception; }

  /** The canonical JSON of a value, or the refusal; a refusal of the generated class is unwrapped first. */
  private static String answerOf(Call call) throws Exception {
    long start = System.nanoTime();
    String answer = untimedAnswerOf(call);
    long elapsed = System.nanoTime() - start;
    return elapsed > MAX_NANOSECONDS_PER_ANSWER ? "too slow: " + elapsed / 1_000_000 + " ms" : answer;
  }

  private static String untimedAnswerOf(Call call) throws Exception {
    try {
      return JSON.writeValueAsString(canonical(call.value()));
    } catch (InvocationTargetException wrapped) {
      if (wrapped.getCause() instanceof IllegalArgumentException) return "invalid at evaluate";
      throw wrapped;
    } catch (IllegalArgumentException refused) {
      return "invalid at evaluate";
    }
  }
}
