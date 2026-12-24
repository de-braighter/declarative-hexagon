package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static cloud.debraighter.hexagon.examples.GeneratedRules.*;
import static cloud.debraighter.hexagon.examples.RuleExampleData.*;

/** Runs the 5,000 generated cases of conformance/rules/LAWS.md in the interpreter and in generated Java. */
class GeneratedCasesTest {
  private static final String PACKAGE = "generated.cases";
  private static final int GENERATED_CASES = 5000;
  private static final long NANOSECONDS_PER_CASE = 2_000_000_000L;
  private static final Pattern FROZEN_HASH = Pattern.compile("sha256 of `generated\\.jsonl` is `([0-9a-f]{64})`");
  @TempDir Path directory;

  /** One case read from generated.jsonl, with its plan when its document compiles. */
  private record Generated(JsonNode row, Kernel.Plan plan, String compileRefusal) {
    String id() { return row.required("id").asText(); }
  }

  @Test
  void bothPathsAnswerEveryGeneratedCaseAsTheOracle() throws Exception {
    // The cases must not run before LAWS.md freezes them (section 4), so the test waits for the amendment.
    var frozen = FROZEN_HASH.matcher(Files.readString(FIXTURES.resolve("LAWS.md")));
    assumeTrue(frozen.find(), "the generated cases are not frozen yet");
    byte[] text = Files.readAllBytes(FIXTURES.resolve("generated.jsonl"));
    assertEquals(frozen.group(1), HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text)));

    List<Generated> cases = compileAll(new String(text, StandardCharsets.UTF_8).lines().toList());
    assertEquals(GENERATED_CASES, cases.size());
    try (var loader = compile(directory.resolve("sources"), directory)) {
      List<String> differences = new ArrayList<>();
      for (Generated generated : cases) differences.addAll(differencesOf(generated, loader));
      assertEquals(List.of(), differences, differences.size() + " differences");
    }
  }

  private List<Generated> compileAll(List<String> lines) throws Exception {
    List<Generated> cases = new ArrayList<>();
    Path sources = Files.createDirectories(directory.resolve("sources"));
    for (String line : lines) {
      JsonNode row = JSON.readTree(line);
      Path file = Files.writeString(directory.resolve("case.yaml"), row.required("document").asText());
      try {
        Kernel.Plan plan = RuleCompiler.compile(file).get(row.required("rule").asText());
        RuleSource.write(plan, PACKAGE, row.required("id").asText(), sources);
        cases.add(new Generated(row, plan, null));
      } catch (IllegalArgumentException refusal) {
        cases.add(new Generated(row, null, refusal.getMessage()));
      }
    }
    return cases;
  }

  private static List<String> differencesOf(Generated generated, ClassLoader loader) throws Exception {
    String expected = expectedOf(generated.row());
    if (generated.plan() == null) {
      String answered = "invalid at compile";
      return expected.equals(answered) ? List.of() : List.of(differenceOf(generated, "both", expected, answered));
    }
    Class<?> compiled = loader.loadClass(PACKAGE + "." + generated.id());
    Map<String, Object> facts = JSON.convertValue(generated.row().required("facts"), FACTS);
    List<String> differences = new ArrayList<>();
    answer(generated, "interpreter", expected, () -> generated.plan().run(facts), differences);
    answer(generated, "generated", expected, () -> invoke(compiled, facts), differences);
    return differences;
  }

  private interface Run { Object value() throws Exception; }

  private static void answer(Generated generated, String path, String expected, Run run, List<String> differences)
      throws Exception {
    long started = System.nanoTime();
    String answered = answeredOf(run);
    if (System.nanoTime() - started > NANOSECONDS_PER_CASE) answered += ", late";
    if (!expected.equals(answered)) differences.add(differenceOf(generated, path, expected, answered));
  }

  private static String answeredOf(Run run) throws Exception {
    try {
      return JSON.writeValueAsString(canonical(run.value()));
    } catch (IllegalArgumentException refusal) {
      return "invalid at evaluate";
    } catch (InvocationTargetException failure) {
      if (failure.getCause() instanceof IllegalArgumentException) return "invalid at evaluate";
      throw failure;
    }
  }

  /** The oracle's answer as canonical JSON text, so the order of fields counts (L16). */
  private static String expectedOf(JsonNode row) throws Exception {
    if (row.has("invalid")) return "invalid at " + row.required("invalid").asText();
    return JSON.writeValueAsString(JSON.convertValue(row.required("expected"), Object.class));
  }

  private static String differenceOf(Generated generated, String path, String expected, String answered) {
    JsonNode row = generated.row();
    return generated.id() + " " + row.required("law").asText() + " " + path + " (" + row.required("label").asText()
        + "): expected " + expected + ", answered " + answered;
  }
}
