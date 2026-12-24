package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A long text and a value with shared parts are read in a time that grows with their size. Each case here took
 * minutes, or ended the memory, before its repair; the bound is far above what a linear read needs.
 */
class ReadingTimeTest {
  private static final Duration BOUND = Duration.ofSeconds(5);
  private static final int SIGNS = 200_000;
  /** Two parts a level, so a walk that follows each path meets two to this power of parts. */
  private static final int SHARED_LEVELS = 60;

  private static Map<String, Object> definitionOf(String text) {
    return Map.of("title", text, "body", List.of(text, Map.of("fields", List.of("{name} " + text))), "header", "*" + text + "*");
  }

  private static void checkAndBuild(Map<String, Object> definition) {
    Documents.check(definition, Map.of("name", "text"), null, null);
    Documents.model(definition, Map.of("name", "N"), null, null);
  }

  /** A text of opening brackets alone was read once per bracket. */
  @Test
  void aTextOfManyOpeningBracketsIsReadInTime() {
    String brackets = "{".repeat(SIGNS);
    assertTimeout(BOUND, () -> checkAndBuild(definitionOf(brackets)));
    assertEquals(brackets, Documents.model(definitionOf(brackets), Map.of("name", "N"), null, null).get("title"));
  }

  /** A run of spaces inside a text was tried once per space by the pattern that trims the end. */
  @Test
  void aTextOfManySpacesBeforeAnotherSignIsReadInTime() {
    String spaces = "a" + " ".repeat(SIGNS) + "b";
    assertTimeout(BOUND, () -> checkAndBuild(definitionOf(spaces)));
  }

  /** A run of a line was copied once for each value filled into it. */
  @Test
  void aTextOfManyValuesIsReadInTime() {
    String values = "{name}".repeat(SIGNS / "{name}".length());
    assertTimeout(BOUND, () -> checkAndBuild(definitionOf(values)));
  }

  /** The walk that bounds the depth followed a part once for each path to it. */
  @Test
  void dataThatHoldsOnePartManyTimesIsReadInTime() {
    Map<String, Object> part = new LinkedHashMap<>(Map.of("name", "N"));
    for (int level = 0; level < SHARED_LEVELS; level++) part = new LinkedHashMap<>(Map.of("name", "N", "left", part, "right", part));
    Map<String, Object> data = part;
    assertTimeout(BOUND, () -> assertEquals("N", Documents.model(Map.of("title", "{name}", "body", List.of()), data, null, null).get("title")));
  }

  /** Data of a host may hold itself, as a line that names its order. Only a path reads it, so it is built. */
  @Test
  void dataThatHoldsItselfIsBuilt() {
    Map<String, Object> order = new LinkedHashMap<>(Map.of("name", "N"));
    List<Object> lines = new ArrayList<>(List.of(Map.of("order", order, "text", "one"), Map.of("order", order, "text", "two")));
    order.put("lines", lines);
    order.put("self", order);
    Map<String, Object> definition = Map.of("title", "{name}", "body", List.of(Map.of("table", "lines", "columns", List.of("text"))));
    assertTimeout(BOUND, () -> assertEquals("N", Documents.model(definition, order, null, null).get("title")));
  }
}
