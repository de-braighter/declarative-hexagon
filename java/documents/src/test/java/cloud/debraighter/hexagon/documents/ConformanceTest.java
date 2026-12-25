package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of conformance/documents, which every implementation of the document model answers alike. A case
 * of the core must give the model or the refusal of the case, word for word. A case that computes must be refused as
 * the case says the core refuses it. The implementation for Node.js writes the cases; this one did not, so they judge it.
 */
class ConformanceTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  /** The one home of the cases, which no implementation copies. */
  private static final Path CASES_FILE = Path.of("../../conformance/documents/cases.json");
  private static final Path DEFINITION_SCHEMA = Path.of("../../schema/document.schema.json");
  private static final Path MODEL_SCHEMA = Path.of("../../schema/document-model.schema.json");
  private static final int CASES = 107;
  private static final int CORE_CASES = 87;

  private static List<Map<String, Object>> cases() throws IOException {
    return JSON.readValue(CASES_FILE.toFile(), new TypeReference<>() {});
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
  Stream<DynamicTest> answersEveryCaseAsTheCaseSays() throws IOException {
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
    // A case that is lost would be a case that nothing answers.
    assertEquals(CASES, cases().size());
    assertEquals(CORE_CASES, core.size());
  }

  /** A case that answers a model holds a definition that a builder takes, and a model as the schema describes it. */
  @Test
  void everyCaseThatIsBuiltFitsTheSchemas() throws IOException {
    JsonSchemaFactory schemas = JsonSchemaFactory.getInstance(VersionFlag.V202012);
    JsonSchema definition = schemas.getSchema(DEFINITION_SCHEMA.toUri());
    JsonSchema model = schemas.getSchema(MODEL_SCHEMA.toUri());
    for (Map<String, Object> testCase : cases()) {
      if (!testCase.containsKey("model")) continue;
      String name = (String) testCase.get("name");
      assertEquals(Set.of(), definition.validate(JSON.valueToTree(testCase.get("definition"))), name);
      assertEquals(Set.of(), model.validate(JSON.valueToTree(testCase.get("model"))), name);
    }
  }
}
