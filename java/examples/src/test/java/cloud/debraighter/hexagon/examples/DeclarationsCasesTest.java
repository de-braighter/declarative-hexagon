package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Declarations;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of the declarations: every build must read each weave file into the same model and find the
 * same problems. With -Dconformance.write=true the test writes the answers instead, for a person to review.
 */
class DeclarationsCasesTest {
  private static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/declarations");
  // The model holds a decimal as the weave file's reader does, a BigDecimal, so an answer is read the same way.
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
  private static final boolean WRITE = Boolean.getBoolean("conformance.write");

  @TestFactory
  Stream<DynamicTest> everyBuildReadsTheDeclarationsAlike() throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile()).path("cases");
    return StreamSupport.stream(cases.spliterator(), false)
        .map(testCase -> dynamicTest(testCase.path("name").asText(), () -> judge(testCase)));
  }

  private static void judge(JsonNode testCase) throws IOException {
    Path weave = ROOT.resolve(testCase.path("input").path("weave").asText());
    Path answerFile = CASES.resolve(testCase.path("answer").asText());
    ObjectNode answer = answerOf(weave);
    if (WRITE) {
      Files.writeString(answerFile, JSON.writeValueAsString(answer) + "\n");
      return;
    }
    // A decimal of the model, such as minLength: 1.0, is written as 1, so the answer is compared as it reads back.
    assertEquals(JSON.readTree(answerFile.toFile()), JSON.readTree(JSON.writeValueAsString(answer)));
  }

  /** The model and the sorted problems, or that the weave file is refused for its form. */
  private static ObjectNode answerOf(Path weave) throws IOException {
    ObjectNode answer = JSON.createObjectNode();
    Declarations declarations;
    try {
      declarations = Declarations.read(weave);
    } catch (IllegalArgumentException | IOException refused) {
      return answer.put("refused", true);
    }
    answer.set("model", DeclarationsModel.of(declarations, weave.getParent()));
    answer.set("problems", JSON.valueToTree(problemsOf(declarations)));
    return answer;
  }

  /** A path of the machine is written from the root of the repository, so that every checkout gives one answer. */
  private static List<String> problemsOf(Declarations declarations) {
    String root = ROOT + "/";
    return declarations.problems().stream().map(problem -> problem.replace(root, "")).sorted().toList();
  }
}
