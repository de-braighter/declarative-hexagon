package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.ArchiveLines.*;

import cloud.debraighter.hexagon.rules.DecisionArchive;
import cloud.debraighter.hexagon.rules.VersionedReplay;
import com.fasterxml.jackson.core.json.JsonWriteFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Writes Java's answer into every line of archive.jsonl, as ARCHIVE.md §5 states, and stops where it differs from a
 * class the generator stated. Every throw other than a refusal of the archive passes and stops it too. Run its main
 * from java/spring-examples with the test classpath after every pass of the generator; no test runs it.
 */
public class WriteArchiveAnswers {
  private static final ObjectMapper ASCII = JsonMapper.builder(JSON.getFactory().copy())
      .enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

  public static void main(String[] arguments) throws Exception {
    Path file = RuleExampleData.FIXTURES.resolve(arguments.length > 0 ? arguments[0] : "archive.jsonl");
    List<String> written = new ArrayList<>();
    List<String> stops = new ArrayList<>();
    for (String text : Files.readAllLines(file)) {
      ObjectNode row = (ObjectNode) JSON.readTree(text);
      try {
        written.add(ASCII.writeValueAsString(answered(row)));
      } catch (IllegalStateException stop) {
        stops.add(row.required("id").textValue() + ": " + stop.getMessage());
      }
    }
    if (!stops.isEmpty()) throw new IllegalStateException(stops.size() + " stops:\n" + String.join("\n", stops));
    Files.writeString(file, String.join("\n", written) + "\n");
    System.out.println(written.size() + " lines answered");
  }

  static ObjectNode answered(ObjectNode row) throws IOException {
    JsonNode stated = row.get("class");
    boolean generated = row.required("oracle").textValue().equals("generator");
    // The generator states the answer of its value lines; Java must give the same one (ARCHIVE.md H2).
    JsonNode statedValue = generated ? row.get("expected") : null;
    for (String field : List.of("expected", "invalid", "decision", "releaseFile", "left")) row.remove(field);
    if (row.required("call").textValue().equals("record")) row.remove("evidence");
    Path directory = Files.createTempDirectory("archive");
    materialize(row, directory);
    ObjectNode answer = answerOf(row, directory);
    String answerClass = answer.has("invalid") ? answer.get("invalid").textValue() : "value";
    if (stated != null && !stated.textValue().equals(answerClass)) {
      throw new IllegalStateException("Java answers " + answer + ", the generator " + stated);
    }
    if (statedValue != null && !statedValue.equals(answer.get("expected"))) {
      throw new IllegalStateException("Java answers " + answer + ", the generator " + statedValue);
    }
    return row.setAll(answer);
  }

  static ObjectNode answerOf(JsonNode row, Path directory) throws IOException {
    ObjectNode answer = JSON.createObjectNode();
    DecisionArchive archive = new DecisionArchive(directory);
    String call = row.required("call").textValue();
    return switch (call) {
      case "record" -> recordAnswer(row, directory, answer);
      case "identify" -> identifyAnswer(row, answer);
      case "list" -> listAnswer(archive, answer);
      case "read" -> readAnswer(row, archive, answer);
      case "replay" -> replayAnswer(row, archive, answer);
      default -> throw new IllegalStateException("unknown call " + call);
    };
  }

  /** Records a line's evidence, twice for a repeat, and answers both files; checks law A1 on Java's own files. */
  private static ObjectNode recordAnswer(JsonNode row, Path directory, ObjectNode answer) throws IOException {
    DecisionArchive archive = new DecisionArchive(directory);
    String id;
    try {
      id = recordInto(archive, row);
    } catch (IllegalStateException failed) {
      // The archive wraps only a failure of the files so; any other is a fault of the harness and stops the writer.
      if (!(failed.getCause() instanceof IOException)) throw failed;
      return answer.put("invalid", "record").set("left", leftOf(directory));
    } catch (IllegalArgumentException refused) {
      // What a refused record leaves is part of its answer: nothing new, and a file that stood as it stood (C1, A2).
      return answer.put("invalid", "record").set("left", leftOf(directory));
    }
    if (row.path("runs").asInt(1) == 2 && !recordInto(archive, row).equals(id)) {
      throw new IllegalStateException("a second record answers another identifier");
    }
    String decision = Files.readString(directory.resolve("decisions").resolve(id), StandardCharsets.UTF_8);
    String documentId = DecisionArchive.documentId(mappingOf(row.required("documents")));
    String release = Files.readString(directory.resolve("releases").resolve(documentId), StandardCharsets.UTF_8);
    if (!hashOf(decision).equals(id) || !hashOf(release).equals(documentId)) {
      throw new IllegalStateException("a file is not named by its SHA-256");
    }
    return answer.put("decision", decision).put("releaseFile", release).put("evidence", id);
  }

  private static ObjectNode identifyAnswer(JsonNode row, ObjectNode answer) {
    try {
      return answer.put("expected", identifierOf(row));
    } catch (IllegalArgumentException | IllegalStateException refused) {
      return answer.put("invalid", "identify");
    }
  }

  private static ObjectNode listAnswer(DecisionArchive archive, ObjectNode answer) {
    try {
      return answer.set("expected", JSON.valueToTree(archive.decisions()));
    } catch (IOException refused) {
      return answer.put("invalid", "list");
    }
  }

  private static ObjectNode readAnswer(JsonNode row, DecisionArchive archive, ObjectNode answer) {
    try {
      return answer.set("expected", evidenceOf(archive.read(row.required("evidence").textValue())));
    } catch (IllegalArgumentException | IOException refused) {
      return answer.put("invalid", "read");
    }
  }

  private static ObjectNode replayAnswer(JsonNode row, DecisionArchive archive, ObjectNode answer) {
    String id = row.required("evidence").textValue();
    try {
      archive.read(id);
    } catch (IllegalArgumentException | IOException refused) {
      return answer.put("invalid", "read");
    }
    try {
      var trusted = trustedOf(row);
      var replay = trusted == null ? VersionedReplay.replay(archive, id) : VersionedReplay.replay(archive, id, trusted);
      return answer.set("expected", replayOf(replay));
    } catch (IllegalArgumentException | IllegalStateException | IOException refused) {
      return answer.put("invalid", "replay");
    }
  }

  /** Every path under the directory, sorted, with the SHA-256 of a file's bytes or `folder`. */
  static ObjectNode leftOf(Path directory) throws IOException {
    ObjectNode left = JSON.createObjectNode();
    try (var paths = Files.walk(directory)) {
      for (Path path : paths.sorted().toList()) {
        if (path.equals(directory)) continue;
        String name = directory.relativize(path).toString().replace('\\', '/');
        left.put(name, Files.isDirectory(path) ? "folder" : hashOf(Files.readAllBytes(path)));
      }
    }
    return left;
  }

  static String hashOf(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  static String hashOf(String text) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
