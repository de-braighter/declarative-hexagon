package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of the texts: each value in each form of a locale, as every implementation must write it, and the
 * refusal of a locale that no document can be written in. The implementation for Node.js writes the cases.
 */
class TextCasesTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path CASES_FILE = Path.of("../../conformance/documents/text-cases.json");
  private static final List<String> LOOK = List.of("locale", "group", "decimal", "currency");
  private static final Function<String, byte[]> NO_IMAGE = path -> { throw new IllegalArgumentException("no image " + path); };
  private static final int CASES = 103;

  private static JsonNode file() throws IOException {
    return JSON.readTree(CASES_FILE.toFile());
  }

  private static Map<String, Object> look(JsonNode testCase) {
    Map<String, Object> look = new LinkedHashMap<>();
    for (String key : LOOK) if (testCase.has(key)) look.put(key, testCase.get(key).asText());
    return look;
  }

  /** The theme as a build makes it, so a refusal of a locale is that of a build. */
  @SuppressWarnings("unchecked") // the model holds its theme as an object
  private static Map<String, Object> theme(Map<String, Object> look) {
    Map<String, Object> definition = new LinkedHashMap<>(Map.of("title", "T", "body", "x"));
    definition.put("theme", look);
    return (Map<String, Object>) Documents.model(definition, null, null, NO_IMAGE).get("theme");
  }

  private static List<String> texts(Map<String, Object> theme, JsonNode values) {
    List<String> texts = new ArrayList<>();
    for (JsonNode shown : values) {
      Object value = JSON.convertValue(shown.get("value"), Object.class);
      texts.add(Values.shown(Values.cell(value, shown.get("format").asText()), theme));
    }
    return texts;
  }

  private static void answers(JsonNode testCase, JsonNode values) {
    if (testCase.has("error")) {
      assertEquals(testCase.get("error").asText(), assertThrows(IllegalArgumentException.class, () -> theme(look(testCase))).getMessage());
      return;
    }
    List<String> expected = StreamSupport.stream(testCase.get("texts").spliterator(), false).map(JsonNode::asText).toList();
    assertEquals(expected, texts(theme(look(testCase)), values));
  }

  @TestFactory
  Stream<DynamicTest> everyTextIsThatOfTheSharedCases() throws IOException {
    JsonNode file = file();
    return StreamSupport.stream(file.get("cases").spliterator(), false)
        .map(testCase -> DynamicTest.dynamicTest(look(testCase).toString(), () -> answers(testCase, file.get("values"))));
  }

  @Test
  void noCaseIsLost() throws IOException {
    assertEquals(CASES, file().get("cases").size());
  }
}
