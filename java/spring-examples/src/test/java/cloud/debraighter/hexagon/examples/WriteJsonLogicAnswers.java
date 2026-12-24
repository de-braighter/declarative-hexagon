package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.JsonLogicLines.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonWriteFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes Java's answer into every line of jsonlogic.jsonl that holds none, as JSONLOGIC.md §4 states. It stops when
 * Java's answer differs from a decision line's or an answered line's answer, from a generator line's class, or between the two runs of a
 * repeat. Every throw other than the provider's refusal passes and stops it too. Run its main from
 * java/spring-examples with the test classpath, after every run of the generator; no test runs it.
 */
public class WriteJsonLogicAnswers {
  /** Writes every character beyond ASCII as an escape, so a lone surrogate of an answer survives the file. */
  private static final ObjectMapper ASCII = JsonMapper.builder().enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

  /** Answers jsonlogic.jsonl, or the file of the fixtures that the one argument names, such as the findings. */
  public static void main(String[] arguments) throws Exception {
    Path file = RuleExampleData.FIXTURES.resolve(arguments.length == 1 ? arguments[0] : "jsonlogic.jsonl");
    List<String> written = new ArrayList<>();
    List<String> stops = new ArrayList<>();
    for (String text : Files.readAllLines(file)) {
      try {
        written.add(answeredLineOf(text));
      } catch (IllegalStateException stop) {
        stops.add(stop.getMessage());
      }
    }
    if (!stops.isEmpty()) throw new IllegalStateException(stops.size() + " stops:\n" + String.join("\n", stops));
    Files.writeString(file, String.join("\n", written) + "\n");
    System.out.println(written.size() + " lines answered");
  }

  static String answeredLineOf(String text) throws JsonProcessingException {
    JsonNode row = parsed(text);
    var provider = providerOf(row);
    Answer answer = runOf(provider, row);
    String id = row.required("id").asText();
    if (row.path("runs").asInt(1) == 2 && !answer.equals(runOf(provider, row))) {
      throw new IllegalStateException(id + ": two runs of one provider answer differently");
    }
    String oracle = row.required("oracle").asText();
    // A line answered by an earlier run keeps its text, so a second run appends no second answer.
    if (oracle.equals("decision") || row.has("expected") || row.has("invalid")) {
      if (!answer.equals(writtenOf(row))) throw new IllegalStateException(id + ": Java answers " + answer);
      return text;
    }
    if (oracle.equals("generator") && !answer.answerClass().equals(row.required("class").asText())) {
      throw new IllegalStateException(id + ": Java answers " + answer + ", the generator " + row.get("class"));
    }
    String field = answer.isValue() ? "\"expected\": " + ASCII.writeValueAsString(answer.expected())
        : "\"invalid\": \"" + answer.invalid() + "\"";
    return text.substring(0, text.length() - 1) + ", " + field + "}";
  }

  private static JsonNode parsed(String text) {
    try {
      return JSON.readTree(text);
    } catch (java.io.IOException error) {
      throw new IllegalStateException(error);
    }
  }
}
