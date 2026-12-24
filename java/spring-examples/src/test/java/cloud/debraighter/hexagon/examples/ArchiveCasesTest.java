package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.ArchiveLines.JSON;
import static cloud.debraighter.hexagon.examples.ArchiveLines.materialize;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Java's archive answers every line of archive.jsonl as WriteArchiveAnswers wrote it, within the time of ARCHIVE.md
 * §6. The lines of the generator's oracle state their answers themselves, so this test judges Java by them too.
 */
class ArchiveCasesTest {
  private static final int ARCHIVE_LINES = 1362;
  private static final int FINDING_LINES = 5;
  private static final long MAX_NANOSECONDS_PER_LINE = 2_000_000_000L;
  private static final List<String> ANSWERS = List.of("expected", "invalid", "decision", "releaseFile", "left");

  /** Lines nest values about 1,000 levels deep, which the harness's recursive canonical form follows. */
  private static final long STACK_BYTES = 512L << 20;

  @Test
  void theArchiveAnswersEachLineAsItWasWritten() throws Exception {
    judge("archive.jsonl", ARCHIVE_LINES);
  }

  @Test
  void theArchiveAnswersEachFindingAsItWasWritten() throws Exception {
    judge("archive-findings.jsonl", FINDING_LINES);
  }

  private static void judge(String file, int count) throws Exception {
    List<String> lines = Files.readAllLines(RuleExampleData.FIXTURES.resolve(file));
    assertEquals(count, lines.size());
    List<String> differences = new ArrayList<>();
    Exception[] failure = new Exception[1];
    Thread runner = new Thread(null, () -> {
      try {
        differences.addAll(differencesOf(lines));
      } catch (Exception thrown) {
        failure[0] = thrown;
      }
    }, "archive-cases", STACK_BYTES);
    runner.start();
    runner.join();
    if (failure[0] != null) throw failure[0];
    assertEquals(List.of(), differences);
  }

  private static List<String> differencesOf(List<String> lines) throws Exception {
    List<String> differences = new ArrayList<>();
    for (String text : lines) {
      JsonNode row = JSON.readTree(text);
      Path directory = Files.createTempDirectory("archive");
      long start = System.nanoTime();
      materialize(row, directory);
      ObjectNode answer = WriteArchiveAnswers.answerOf(row, directory);
      long elapsed = System.nanoTime() - start;
      if (!answer.equals(writtenOf(row)) || elapsed > MAX_NANOSECONDS_PER_LINE) {
        differences.add(row.required("id").asText() + ": " + answer + " in " + elapsed / 1_000_000 + " ms");
      }
    }
    return differences;
  }

  /** The answer a line holds: for a record its two files and its identifier, else its value or refusal. */
  private static ObjectNode writtenOf(JsonNode row) {
    ObjectNode written = JSON.createObjectNode();
    for (String field : ANSWERS) {
      if (row.has(field)) written.set(field, row.get(field));
    }
    if (row.required("call").asText().equals("record") && row.has("evidence")) {
      written.set("evidence", row.get("evidence"));
    }
    return written;
  }
}
