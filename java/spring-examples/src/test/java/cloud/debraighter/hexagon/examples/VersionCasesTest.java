package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.GeneratedRules.canonical;
import static cloud.debraighter.hexagon.examples.RuleExampleData.FACTS;
import static cloud.debraighter.hexagon.examples.RuleExampleData.FIXTURES;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.generator.VersionSource;
import cloud.debraighter.hexagon.rules.VersionedRules;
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

/** The shared cases of VERSIONS.md, which Node answers too: the interpreter on every line, the generated class on runs. */
class VersionCasesTest {
  private static final int VERSION_LINES = 1657;
  private static final int CONTRACT_LINES = 602;
  private static final int FINDING_LINES = 5;
  @TempDir Path directory;

  @Test
  void theInterpreterAndTheGeneratedClassAnswerTheGeneratedLines() throws Exception {
    assertEquals(List.of(), differencesOf("versions.jsonl", VERSION_LINES), "differences");
  }

  @Test
  void theGeneratedClassAnswersTheLinesThatJavaWrote() throws Exception {
    assertEquals(List.of(), differencesOf("version-contracts.jsonl", CONTRACT_LINES), "differences");
  }

  @Test
  void theDocumentsOfFindingF6AreRefusedAsNodeRefusesThem() throws Exception {
    assertEquals(List.of(), differencesOf("version-findings.jsonl", FINDING_LINES), "differences");
  }

  private List<String> differencesOf(String file, int count) throws Exception {
    List<String> lines = Files.readAllLines(FIXTURES.resolve(file));
    assertEquals(count, lines.size());
    List<JsonNode> rows = new ArrayList<>();
    for (String text : lines) rows.add(JSON.readTree(text));
    List<String> differences = new ArrayList<>();
    for (JsonNode row : rows) {
      String expected = VersionAnswers.expectedOf(row);
      String answered = VersionAnswers.answerOf(row);
      if (!expected.equals(answered)) differences.add(idOf(row) + " interpreter: expected " + expected + ", answered " + answered);
    }
    differences.addAll(generatedDifferencesOf(rows));
    return differences;
  }

  private static String idOf(JsonNode row) {
    return row.required("id").asText();
  }

  /** One generated class per library and selector that compiles; each run line of it is answered by that class. */
  private List<String> generatedDifferencesOf(List<JsonNode> rows) throws Exception {
    Path sources = Files.createDirectories(directory.resolve("sources"));
    Map<String, String> classesByLibrary = new LinkedHashMap<>();
    Map<String, String> refusalsByLibrary = new LinkedHashMap<>();
    for (JsonNode row : rows) {
      if (!row.required("call").asText().equals(VersionAnswers.RUN)) continue;
      String library = libraryOf(row);
      if (classesByLibrary.containsKey(library) || refusalsByLibrary.containsKey(library)) continue;
      writeClass(row, library, sources, classesByLibrary, refusalsByLibrary);
    }
    List<String> differences = new ArrayList<>();
    // A file without a class to write, such as the lines of fingerprints alone, has nothing for javac.
    if (classesByLibrary.isEmpty() && refusalsByLibrary.isEmpty()) return differences;
    try (var loader = GeneratedRules.compile(sources, directory)) {
      for (JsonNode row : rows) {
        if (!row.required("call").asText().equals(VersionAnswers.RUN)) continue;
        String library = libraryOf(row);
        String expected = VersionAnswers.expectedOf(row);
        String generated = refusalsByLibrary.containsKey(library) ? refusalsByLibrary.get(library)
            : generatedAnswerOf(loader.loadClass(classesByLibrary.get(library)), row);
        if (!expected.equals(generated)) differences.add(idOf(row) + " generated: expected " + expected + ", answered " + generated);
      }
    }
    return differences;
  }

  private static String libraryOf(JsonNode row) throws Exception {
    return JSON.writeValueAsString(row.required("documents")) + " " + row.required("selector").asText();
  }

  private static void writeClass(JsonNode row, String library, Path sources, Map<String, String> classesByLibrary,
      Map<String, String> refusalsByLibrary) throws Exception {
    String packageName = "generated.versions." + idOf(row);
    try {
      var plan = VersionedRules.load(VersionAnswers.textsOf(row.get("documents")),
          VersionAnswers.textsOf(row.get("predecessorPins"))).selector(row.required("selector").asText());
      try {
        VersionSource.write(plan, packageName, "Selection", sources);
      } catch (IllegalArgumentException refused) {
        refusalsByLibrary.put(library, "refused by the generator: " + refused.getMessage());
        return;
      }
      classesByLibrary.put(library, packageName + ".Selection");
    } catch (IllegalArgumentException refused) {
      refusalsByLibrary.put(library, "invalid at compile");
    }
  }

  private static String generatedAnswerOf(Class<?> generated, JsonNode row) throws Exception {
    try {
      Object value = generated.getMethod("run", Map.class).invoke(null, JSON.convertValue(row.required("facts"), FACTS));
      return JSON.writeValueAsString(canonical(value));
    } catch (InvocationTargetException wrapped) {
      // Any other failure of the generated class is a difference of its line, not the end of the run.
      return wrapped.getCause() instanceof IllegalArgumentException ? "invalid at evaluate"
          : "crash: " + wrapped.getCause();
    }
  }
}
