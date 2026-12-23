package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The cases of portloom's doc, which every port of the document model answers alike. A case of the core must give
 * portloom's model or its refusal, word for word. A case that computes must be refused as portloom's core refuses it.
 */
class ConformanceTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final int CASES = 96;
  private static final int CORE_CASES = 76;

  private static List<Map<String, Object>> cases() throws IOException {
    try (InputStream cases = ConformanceTest.class.getResourceAsStream("/portloom/cases.json")) {
      return JSON.readValue(cases, new TypeReference<>() {});
    }
  }

  /** The same value with every number as a Double, since JSON knows one kind of number. */
  private static Object plain(Object value) {
    if (value instanceof Number number) return number.doubleValue();
    if (value instanceof List<?> list) return list.stream().map(ConformanceTest::plain).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    if (!(value instanceof Map<?, ?> map)) return value;
    Map<String, Object> out = new LinkedHashMap<>();
    map.forEach((name, member) -> out.put(String.valueOf(name), plain(member)));
    return out;
  }

  @SuppressWarnings("unchecked") // the cases hold objects where the model does
  private static Map<String, Object> answer(Map<String, Object> testCase) {
    Map<String, String> images = (Map<String, String>) testCase.getOrDefault("images", Map.of());
    Function<String, byte[]> image = path -> {
      if (!images.containsKey(path)) throw new IllegalArgumentException("the image " + path + " is not among the images of the case");
      return Base64.getDecoder().decode(images.get(path));
    };
    return Documents.model(testCase.get("definition"), (Map<String, Object>) testCase.get("data"), testCase.get("theme"), image);
  }

  @TestFactory
  Stream<DynamicTest> answersEveryCaseAsPortloomDoes() throws IOException {
    return cases().stream().map(testCase -> DynamicTest.dynamicTest((String) testCase.get("name"), () -> {
      boolean core = Boolean.TRUE.equals(testCase.get("core"));
      String refusal = (String) testCase.get(core ? "error" : "coreError");
      if (refusal != null) {
        assertEquals(refusal, assertThrows(IllegalArgumentException.class, () -> answer(testCase)).getMessage());
      } else {
        assertEquals(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(plain(testCase.get("model"))),
            JSON.writerWithDefaultPrettyPrinter().writeValueAsString(plain(answer(testCase))));
      }
    }));
  }

  @Test
  void theCasesHoldBothKindsOfTheCore() throws IOException {
    List<Map<String, Object>> core = cases().stream().filter(testCase -> Boolean.TRUE.equals(testCase.get("core"))).toList();
    assertTrue(core.stream().anyMatch(testCase -> testCase.containsKey("model")));
    assertTrue(core.stream().anyMatch(testCase -> testCase.containsKey("error")));
    assertTrue(cases().stream().anyMatch(testCase -> testCase.containsKey("coreError")));
    // The copy is whole: a case that is lost on the way would be a case that nothing answers.
    assertEquals(CASES, cases().size());
    assertEquals(CORE_CASES, core.size());
  }
}
