package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of the check: a definition with the shape of its data, and the refusal that every implementation
 * must give when the definition is stored, word for word, or none. The implementation for Node.js writes the cases.
 */
class CheckCasesTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path CASES_FILE = Path.of("../../conformance/documents/check-cases.json");
  private static final int CASES = 76;
  /** Where a definition is stored, no file of an image is at hand. */
  private static final Function<String, byte[]> NO_IMAGE = path -> {
    throw new IllegalArgumentException("the image " + path + " cannot be read where a definition is stored");
  };

  private static List<Map<String, Object>> cases() throws IOException {
    return JSON.readValue(CASES_FILE.toFile(), new TypeReference<>() {});
  }

  private static void answers(Map<String, Object> testCase) {
    Runnable check = () -> Documents.check(testCase.get("definition"), testCase.get("shape"), testCase.get("theme"), NO_IMAGE);
    if (testCase.get("error") == null) {
      assertDoesNotThrow(check::run);
    } else {
      assertEquals(testCase.get("error"), assertThrows(IllegalArgumentException.class, check::run).getMessage());
    }
  }

  @TestFactory
  Stream<DynamicTest> everyCheckAnswersAsTheSharedCases() throws IOException {
    return cases().stream().map(testCase -> DynamicTest.dynamicTest(String.valueOf(testCase.get("name")), () -> answers(testCase)));
  }

  @Test
  void noCaseIsLost() throws IOException {
    assertEquals(CASES, cases().size());
  }
}
