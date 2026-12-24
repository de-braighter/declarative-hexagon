package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.RuleExampleData.FIXTURES;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the answers that Java is the oracle of in VERSIONS.md: those of version-contracts.jsonl. It refuses to write
 * a file in which an answer breaks a relation that the generator stated. Run its main from java/spring-examples with
 * the test classpath; no test runs it.
 */
public final class WriteVersionAnswers {
  private static final Path FILE = FIXTURES.resolve("version-contracts.jsonl");
  /** Writes ASCII only, as the generator does, so the file's hash does not hang on an encoding. */
  private static final ObjectMapper ASCII = JSON.copy().enable(JsonGenerator.Feature.ESCAPE_NON_ASCII);

  private static final List<String> broken = new ArrayList<>();
  private static final JsonNode EXAMPLE_PINS = readExamplePins();

  private static JsonNode readExamplePins() {
    try {
      return JSON.readTree(Path.of("../../example/versioned-renewal/pins.json").toFile());
    } catch (java.io.IOException failure) {
      throw new IllegalStateException(failure);
    }
  }

  private WriteVersionAnswers() {}

  public static void main(String[] arguments) throws Exception {
    StringBuilder answered = new StringBuilder();
    Map<String, JsonNode> firstOfGroups = new LinkedHashMap<>();
    for (String text : Files.readAllLines(FILE, StandardCharsets.UTF_8)) {
      ObjectNode row = (ObjectNode) JSON.readTree(text);
      row.remove("expected");
      row.remove("invalid");
      String answer = VersionAnswers.answerOf(row);
      if (answer.startsWith("invalid at ")) {
        row.put("invalid", answer.substring("invalid at ".length()));
      } else {
        row.set("expected", JSON.readTree(answer));
      }
      checkRelations(row, firstOfGroups);
      answered.append(ASCII.writeValueAsString(row)).append('\n');
    }
    if (!broken.isEmpty()) throw new IllegalStateException(String.join("\n", broken));
    Files.writeString(FILE, answered.toString(), StandardCharsets.UTF_8);
  }

  /** Each stated relation compares a member of this answer with the first line of the group that makes the same call. */
  private static void checkRelations(JsonNode row, Map<String, JsonNode> firstOfGroups) {
    String id = row.required("id").asText();
    // A refused line would satisfy every "differs", so a load or candidates of V3 and the example must give values,
    // as N3 of the re-check asks; a run of the example may be refused by its guards.
    boolean isRun = row.required("call").asText().equals(VersionAnswers.RUN);
    if (!isRun && !row.has("expected")) broken.add(id + " gives no value: invalid at " + row.get("invalid").asText());
    if (row.required("law").asText().equals("H3") && row.required("call").asText().equals("fingerprints")
        && !row.path("expected").equals(EXAMPLE_PINS)) {
      broken.add(id + " does not give the example's pins.json");
    }
    if (!row.has("group")) return;
    String key = row.required("group").asText() + " " + row.required("call").asText();
    JsonNode first = firstOfGroups.putIfAbsent(key, row);
    if (first == null || !row.has("relation")) return;
    row.required("relation").properties().forEach(relation -> {
      JsonNode mine = memberOf(row, relation.getKey());
      JsonNode theirs = memberOf(first, relation.getKey());
      if (mine == null || theirs == null) return;
      boolean same = mine.equals(theirs);
      if (same != relation.getValue().asText().equals("same")) {
        broken.add(row.required("id").asText() + " breaks the relation " + relation + ": " + row.get("expected")
            + (row.has("invalid") ? " invalid at " + row.get("invalid").asText() : ""));
      }
    });
  }

  private static JsonNode memberOf(JsonNode row, String name) {
    JsonNode expected = row.get("expected");
    return expected == null ? null : expected.get(name);
  }
}
