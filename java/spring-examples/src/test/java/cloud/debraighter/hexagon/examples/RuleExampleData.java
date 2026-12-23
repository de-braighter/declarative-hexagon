package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Shared pinned rule documents and exact JSON fixtures. */
final class RuleExampleData {
  static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS);
  static final TypeReference<Map<String, Object>> FACTS = new TypeReference<>() {};
  static final Path FIXTURES = Path.of("src/test/resources/rule-examples");
  private static final Path EXAMPLES = Path.of("../../example");
  static final Path RENEWAL = EXAMPLES.resolve("renewal");

  private RuleExampleData() {}

  static Map<String, Path> libraries(Path directory) throws IOException {
    Map<String, Path> libraries = new LinkedHashMap<>();
    for (String name : List.of("rules", "credit", "collections", "operations")) {
      libraries.put(name, FIXTURES.resolve(name + ".yaml"));
    }
    libraries.put("renewal", RENEWAL.resolve("rules.yaml"));
    libraries.put("versions", EXAMPLES.resolve("versioned-renewal/rules.yaml"));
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
    return libraries;
  }

  static Map<String, Path> schemas() {
    return Map.of("shop", EXAMPLES.resolve("shop/openapi.yaml"),
        "library", EXAMPLES.resolve("library/openapi.yaml"),
        "billing", FIXTURES.resolve("invoices.openapi.yaml"),
        "openapi", RENEWAL.resolve("openapi.yaml"));
  }
}
