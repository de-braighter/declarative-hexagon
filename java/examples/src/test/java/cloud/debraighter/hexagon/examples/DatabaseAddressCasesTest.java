package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.start.Database;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The shared cases of conformance/sql/addresses.json, which the Node.js build reads too. */
class DatabaseAddressCasesTest {
  private static final Path CASES = Path.of("..", "..", "conformance", "sql", "addresses.json");

  @TestFactory
  Stream<DynamicTest> theEnvironmentNamesTheDatabaseOfEachCase() throws Exception {
    JsonNode cases = new ObjectMapper().readTree(CASES.toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> assertEquals(testCase.path("answer").asText(), answerOf(testCase))));
  }

  private static String answerOf(JsonNode testCase) {
    Map<String, String> environment = new TreeMap<>();
    testCase.path("environment").properties().forEach(entry -> environment.put(entry.getKey(), entry.getValue().asText()));
    try {
      String address = Database.of(environment, false).address();
      if (address.startsWith("jdbc:h2:mem:")) return "memory";
      return address.startsWith("jdbc:h2:file:") ? "file" : "postgresql";
    } catch (IllegalArgumentException refusal) {
      return "refused: " + refusal.getMessage();
    }
  }
}
