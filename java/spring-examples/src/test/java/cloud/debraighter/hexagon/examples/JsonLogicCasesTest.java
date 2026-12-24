package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.JsonLogicLines.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The shared cases of JSONLOGIC.md, which Node answers too. Both Java paths call the same provider, so one run judges
 * them; each line is timed, as section 5 measures it.
 */
class JsonLogicCasesTest {
  private static final int JSONLOGIC_LINES = 4110;
  /** The longest time one line may take, as JSONLOGIC.md 5 measures it; a slower line is a difference. */
  private static final long MAX_NANOSECONDS_PER_LINE = 2_000_000_000L;

  @Test
  void theProviderAnswersEachLineAsItWasWritten() throws Exception {
    List<String> lines = Files.readAllLines(RuleExampleData.FIXTURES.resolve("jsonlogic.jsonl"));
    assertEquals(JSONLOGIC_LINES, lines.size());
    List<String> differences = new ArrayList<>();
    for (String text : lines) {
      JsonNode row = JSON.readTree(text);
      long start = System.nanoTime();
      var provider = providerOf(row);
      Answer answer = runOf(provider, row);
      if (row.path("runs").asInt(1) == 2 && !answer.equals(runOf(provider, row))) {
        differences.add(row.required("id").asText() + ": two runs differ");
      }
      long elapsed = System.nanoTime() - start;
      if (!answer.equals(writtenOf(row)) || elapsed > MAX_NANOSECONDS_PER_LINE) {
        differences.add(row.required("id").asText() + ": " + answer + " in " + elapsed / 1_000_000 + " ms");
      }
    }
    assertEquals(List.of(), differences);
  }
}
