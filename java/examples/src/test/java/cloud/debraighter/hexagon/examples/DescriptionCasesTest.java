package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of what an application says about itself: every build must describe each weave file, with
 * the files it is made of, alike, or raise the same problems for the same file. With -Dconformance.write=true the
 * test writes the answers instead, for a person to review.
 */
class DescriptionCasesTest {
  private static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/descriptions");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final boolean WRITE = Boolean.getBoolean("conformance.write");

  @TestFactory
  Stream<DynamicTest> everyBuildDescribesAnApplicationAlike() throws IOException {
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
    assertEquals(JSON.readTree(answerFile.toFile()), answer);
  }

  /** The description, or the file whose problems were raised first and its sorted problems. */
  private static ObjectNode answerOf(Path weave) throws IOException {
    ObjectNode answer = JSON.createObjectNode();
    try {
      answer.set("description", descriptionOf(Weaver.describe(weave)));
    } catch (IllegalArgumentException raised) {
      answer.set("raised", raisedOf(raised.getMessage()));
    }
    return answer;
  }

  private static ObjectNode descriptionOf(Description description) {
    ObjectNode node = JSON.createObjectNode();
    node.set("calls", texts(description.calls()));
    node.set("sends", texts(description.sends()));
    ArrayNode needs = node.putArray("needs");
    description.needs().stream().sorted(Comparator.comparing(Description.Need::address).thenComparing(Description.Need::by))
        .forEach(need -> {
          ObjectNode entry = needs.addObject().put("address", need.address()).put("by", need.by()).put("call", need.call());
          if (need.explicit() == null) {
            entry.putNull("explicit");
          } else {
            entry.put("explicit", need.explicit());
          }
        });
    node.set("wired", texts(description.wired()));
    node.set("hidden", texts(description.hidden()));
    node.set("open", texts(description.open()));
    node.set("required", texts(description.required()));
    node.set("optional", texts(description.optional()));
    return node;
  }

  /** A raised message is the file, a colon, and one problem per line after a dash. */
  private static ObjectNode raisedOf(String message) {
    String root = ROOT + "/";
    String[] lines = message.replace(root, "").split("\n- ");
    ObjectNode node = JSON.createObjectNode().put("file", lines[0].substring(0, lines[0].length() - 1));
    node.set("problems", texts(Arrays.asList(lines).subList(1, lines.length)));
    return node;
  }

  private static ArrayNode texts(Collection<String> values) {
    ArrayNode list = JSON.createArrayNode();
    values.stream().sorted().forEach(list::add);
    return list;
  }
}
