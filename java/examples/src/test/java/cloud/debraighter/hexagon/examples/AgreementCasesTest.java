package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Agreement;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The shared cases of two applications whose messages have to fit: every build must judge them alike. */
class AgreementCasesTest {
  private static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();

  @TestFactory
  Stream<DynamicTest> everyBuildComparesTwoApplicationsAlike() throws IOException {
    JsonNode cases = new ObjectMapper().readTree(ROOT.resolve("conformance/descriptions/agreements.json").toFile()).path("cases");
    return StreamSupport.stream(cases.spliterator(), false).map(testCase -> dynamicTest(testCase.path("name").asText(), () ->
        assertEquals(new Agreement(texts(testCase.path("shared")), texts(testCase.path("problems"))),
            Agreement.between(side(testCase.path("one").asText()), side(testCase.path("other").asText())))));
  }

  private static Agreement.Side side(String weave) throws IOException {
    return new Agreement.Side(weave, Weaver.describe(ROOT.resolve(weave)));
  }

  private static List<String> texts(JsonNode values) {
    return StreamSupport.stream(values.spliterator(), false).map(JsonNode::asText).toList();
  }
}
