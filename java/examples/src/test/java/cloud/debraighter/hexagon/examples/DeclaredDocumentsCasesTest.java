package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.documents.DeclaredDocuments;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

/**
 * The shared cases of the documents that a weave file names: both builds find the same problems in the file, or answer
 * the same models for the same items. With -Dconformance.write=true the test writes the answers instead, for a person
 * to review; node/start/test/documents reads them.
 */
class DeclaredDocumentsCasesTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path FOLDER = Path.of("../../conformance/documents");
  private static final Path ANSWERS_FILE = FOLDER.resolve("declared-answers.json");
  private static final boolean WRITE = Boolean.getBoolean("conformance.write");

  @TempDir Path directory;

  private ObjectNode answer(JsonNode testCase) throws IOException {
    Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\ndocuments: documents.yaml\nresources: { /things: {} }\n");
    Files.writeString(directory.resolve("openapi.yaml"), testCase.get("contract").toString());
    Files.writeString(directory.resolve("documents.yaml"), testCase.get("documents").asText());
    Declarations declarations = Declarations.read(directory.resolve("weave.yaml"));
    List<String> problems = new ArrayList<>(declarations.problems());
    DeclaredDocuments documents = new DeclaredDocuments();
    documents.check(declarations, problems);
    ObjectNode answer = JSON.createObjectNode();
    if (!problems.isEmpty()) {
      ArrayNode told = answer.putArray("problems");
      // The folder of the test differs from run to run.
      problems.forEach(problem -> told.add(problem.replace(directory + "/", "")));
      return answer;
    }
    ArrayNode models = answer.putArray("models");
    for (JsonNode item : testCase.get("items")) {
      try {
        models.add(JSON.<JsonNode>valueToTree(documents.model("/things", (ObjectNode) item)));
      } catch (IllegalArgumentException e) {
        models.addObject().put("refusal", e.getMessage());
      }
    }
    return answer;
  }

  @TestFactory
  Stream<DynamicTest> everyDocumentIsReadAsTheSharedCasesSay() throws IOException {
    JsonNode cases = JSON.readTree(FOLDER.resolve("declared-cases.json").toFile());
    if (WRITE) {
      List<String> lines = new ArrayList<>();
      for (JsonNode testCase : cases) {
        lines.add(JSON.writeValueAsString(testCase.get("name").asText()) + ": " + answer(testCase));
      }
      Files.writeString(ANSWERS_FILE, "{\n" + String.join(",\n", lines) + "\n}\n");
    }
    JsonNode answers = JSON.readTree(ANSWERS_FILE.toFile());
    assertEquals(cases.size(), answers.size());
    return cases.valueStream().map(testCase -> {
      String name = testCase.get("name").asText();
      return DynamicTest.dynamicTest(name, () -> assertEquals(answers.get(name).toPrettyString(), JSON.readTree(answer(testCase).toString()).toPrettyString()));
    });
  }
}
