package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.GeneratedRules.canonical;
import static cloud.debraighter.hexagon.examples.RuleExampleData.FACTS;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;

import cloud.debraighter.hexagon.rules.VersionedRules;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** The answers of the interpreter to the lines of VERSIONS.md, as text that a line's expected answer is compared to. */
final class VersionAnswers {
  static final String FINGERPRINTS = "fingerprints";
  static final String LOAD = "load";
  static final String RUN = "run";
  /** The longest time one answer may take, as LAWS.md 3.3 bounds a decision; a slower answer is a difference. */
  private static final long MAX_NANOSECONDS_PER_ANSWER = 2_000_000_000L;

  private VersionAnswers() {}

  static Map<String, String> textsOf(JsonNode node) {
    Map<String, String> texts = new LinkedHashMap<>();
    if (node != null) node.properties().forEach(entry -> texts.put(entry.getKey(), entry.getValue().asText()));
    return texts;
  }

  /** A line's expected answer: a refusal by its stage, a run's value in its order, any other value sorted. */
  static String expectedOf(JsonNode row) throws Exception {
    if (row.has("invalid")) return "invalid at " + row.required("invalid").asText();
    JsonNode expected = row.required("expected");
    return row.required("call").asText().equals(RUN) ? JSON.writeValueAsString(expected)
        : JSON.writeValueAsString(sorted(JSON.convertValue(expected, Object.class)));
  }

  private static Object sorted(Object value) {
    if (!(value instanceof Map<?, ?> map)) return value;
    Map<String, Object> ordered = new TreeMap<>();
    map.forEach((name, item) -> ordered.put((String) name, sorted(item)));
    return ordered;
  }

  /** The interpreter's answer to a line, timed; a refusal of the release or the selector is one of compile. */
  static String answerOf(JsonNode row) throws Exception {
    long start = System.nanoTime();
    String answer = untimedAnswerOf(row);
    long elapsed = System.nanoTime() - start;
    return elapsed > MAX_NANOSECONDS_PER_ANSWER ? "too slow: " + elapsed / 1_000_000 + " ms" : answer;
  }

  private static String untimedAnswerOf(JsonNode row) throws Exception {
    Map<String, String> documents = textsOf(row.get("documents"));
    String call = row.required("call").asText();
    Object value;
    try {
      if (call.equals(FINGERPRINTS)) return JSON.writeValueAsString(sorted(VersionedRules.fingerprints(documents)));
      VersionedRules release = VersionedRules.load(documents, textsOf(row.get("predecessorPins")));
      if (call.equals(LOAD)) {
        return JSON.writeValueAsString(sorted(Map.of("pins", release.pins(), "release", release.release(),
            "source", release.sourceFingerprint())));
      }
      var plan = release.selector(row.required("selector").asText());
      try {
        value = plan.run(JSON.convertValue(row.required("facts"), FACTS));
      } catch (IllegalArgumentException refused) {
        return "invalid at evaluate";
      }
    } catch (IllegalArgumentException refused) {
      return "invalid at compile";
    } catch (RuntimeException | StackOverflowError crashed) {
      // Any other failure is a difference of its line, not the end of the run (S15 of the re-check).
      return "crash: " + crashed;
    }
    return JSON.writeValueAsString(canonical(value));
  }
}
