package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.GeneratedRules.canonical;
import static cloud.debraighter.hexagon.examples.RuleExampleData.FACTS;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.batch.ChunkWorker;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The shared cases of the chunk worker: a scripted source and store of checkpoints, the steps a worker takes over
 * them, and what each step answers and leaves stored. Node answers them too. With -Dconformance.write=true the
 * answers are written from this build, for a person to review before they are committed.
 */
class ChunkCasesTest {
  private static final Path CASES = Path.of("../../conformance/chunks");
  private static final Path EXAMPLE = Path.of("../../example/chunks");
  private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
  private static final ObjectWriter PRETTY = JSON.writerWithDefaultPrettyPrinter();

  @Test
  void theWorkerAnswersTheSharedCases() throws Exception {
    Map<String, Kernel.Plan> plans = RuleCompiler.compile(EXAMPLE.resolve("rules.yaml"),
        Map.of("openapi", EXAMPLE.resolve("openapi.yaml")));
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    ArrayNode answers = NODES.arrayNode();
    for (JsonNode testCase : cases.required("cases")) answers.add(answerOf(plans, testCase));
    Path file = CASES.resolve("answers.json");
    if (Boolean.getBoolean("conformance.write")) {
      Files.writeString(file, PRETTY.writeValueAsString(answers) + "\n");
      return;
    }
    JsonNode expected = JSON.readTree(file.toFile());
    // Read back as text, so a number compares by its value, not by the node type the answer was built with.
    answers = (ArrayNode) JSON.readTree(PRETTY.writeValueAsString(answers));
    for (int position = 0; position < answers.size(); position++) {
      assertEquals(expected.path(position), answers.path(position), cases.required("cases").path(position).path("name").asText());
    }
    assertEquals(expected.size(), answers.size());
  }

  private static ObjectNode answerOf(Map<String, Kernel.Plan> plans, JsonNode testCase) {
    ObjectNode answer = NODES.objectNode().put("name", testCase.required("name").asText());
    ScriptedSource source = new ScriptedSource(testCase.required("deliveries"));
    ScriptedCheckpoints checkpoints;
    ChunkWorker worker;
    try {
      checkpoints = new ScriptedCheckpoints(stateOf(testCase.required("start")));
      Kernel.Plan plan = plans.get(textAt(testCase, "rule"));
      if (plan == null) throw malformed("no rule " + textAt(testCase, "rule"));
      ChunkWorker.Fold fold = ChunkWorker.interpreted(plan);
      if (!testCase.required("context").isObject()) throw malformed("context must be an object");
      Map<String, Object> context = JSON.convertValue(testCase.required("context"), FACTS);
      JsonNode limit = testCase.required("limit");
      if (!limit.isIntegralNumber() || !limit.canConvertToInt()) throw malformed("limit must be a whole number");
      worker = new ChunkWorker(source, checkpoints, fold, textAt(testCase, "input"), context, limit.asInt());
    } catch (RuntimeException refusal) {
      return answer.set("start", refusalOf(refusal));
    }
    answer.set("start", NODES.objectNode().put("started", true));
    ArrayNode steps = answer.putArray("steps");
    for (JsonNode step : testCase.required("steps")) {
      if (!step.isObject()) throw malformed("a step must be an object");
      steps.add(stepOf(worker, source, checkpoints, step));
    }
    return answer;
  }

  private static ObjectNode stepOf(ChunkWorker worker, ScriptedSource source, ScriptedCheckpoints checkpoints,
      JsonNode step) {
    source.prepare(step, checkpoints);
    checkpoints.prepare(step);
    ObjectNode answer = NODES.objectNode();
    try {
      if (step.has("run") && !step.required("run").isBoolean()) throw malformed("run must be true");
      if (step.path("run").asBoolean()) {
        answer.set("result", JSON.valueToTree(canonical(worker.run())));
      } else {
        answer.set("state", jsonOf(worker.step()));
      }
    } catch (Exception refusal) {
      answer.set("refused", refusalOf(refusal));
    }
    answer.set("stored", jsonOf(checkpoints.stored));
    answer.set("calls", source.calls);
    source.calls = NODES.arrayNode();
    return answer;
  }

  private static ObjectNode refusalOf(Exception refusal) {
    return NODES.objectNode().put("message", refusal.getMessage());
  }

  static ChunkWorker.State stateOf(JsonNode state) {
    JsonNode revision = state.required("revision");
    if (!revision.isIntegralNumber() || !revision.canConvertToLong()) throw malformed("revision must be a whole number");
    String phase = textAt(state, "phase");
    if (Arrays.stream(ChunkWorker.Phase.values()).noneMatch(member -> member.name().equals(phase))) {
      throw malformed("phase " + phase);
    }
    return new ChunkWorker.State(revision.asLong(), ChunkWorker.Phase.valueOf(phase), textAt(state, "token"),
        textOrNullAt(state, "checkpoint"), textOrNullAt(state, "result"));
  }

  /** A case that breaks its own form is a fault of the case, never an answer of a worker. */
  private static AssertionError malformed(String what) {
    return new AssertionError("malformed case: " + what);
  }

  private static String textAt(JsonNode row, String name) {
    JsonNode text = row.required(name);
    if (!text.isTextual()) throw malformed(name + " must be a text");
    return text.asText();
  }

  private static String textOrNullAt(JsonNode row, String name) {
    return row.required(name).isNull() ? null : textAt(row, name);
  }

  static ObjectNode jsonOf(ChunkWorker.State state) {
    return NODES.objectNode().put("revision", state.revision()).put("phase", state.phase().name())
        .put("token", state.token()).put("checkpoint", state.checkpoint()).put("result", state.result());
  }

  /** A source that answers each token by the case's deliveries, unless the step says it fails. */
  private static final class ScriptedSource implements ChunkWorker.Source {
    private final JsonNode deliveries;
    private ArrayNode calls = NODES.arrayNode();
    private JsonNode step = NODES.objectNode();
    private ScriptedCheckpoints checkpoints;
    /** Another worker goes on once in a step, before the first request of it. */
    private boolean progressed;

    ScriptedSource(JsonNode deliveries) {
      this.deliveries = deliveries;
    }

    void prepare(JsonNode step, ScriptedCheckpoints checkpoints) {
      this.step = step;
      this.checkpoints = checkpoints;
      this.progressed = false;
    }

    @Override
    public ChunkWorker.Delivery request(String token, int limit) throws Exception {
      calls.add(NODES.objectNode().put("request", token).put("limit", limit));
      String request = step.path("request").asText("");
      if (step.has("progress") && !progressed) checkpoints.stored = stateOf(step.required("progress"));
      progressed = true;
      if (request.equals("fails")) throw new Exception("the request failed");
      JsonNode delivery = step.has("deliver") ? step.required("deliver") : deliveries.required(token);
      if (!delivery.required("items").isArray()) throw malformed("items must be a list");
      List<Map<String, Object>> items = new ArrayList<>();
      for (JsonNode item : delivery.required("items")) items.add(JSON.convertValue(item, FACTS));
      String deliveredToken = delivery.has("token") ? textAt(delivery, "token") : token;
      return new ChunkWorker.Delivery(deliveredToken, items, textOrNullAt(delivery, "next"));
    }

    @Override
    public void finish(String token) throws Exception {
      calls.add(NODES.objectNode().put("finish", token));
      if (step.path("finish").asText("").equals("fails")) throw new Exception("the finish failed");
    }
  }

  /** A store of one checkpoint whose commit may lose its answer, or meet the progress of another worker. */
  private static final class ScriptedCheckpoints implements ChunkWorker.Checkpoints {
    private ChunkWorker.State stored;
    private JsonNode step = NODES.objectNode();
    private int loads;

    ScriptedCheckpoints(ChunkWorker.State stored) {
      this.stored = stored;
    }

    void prepare(JsonNode step) {
      this.step = step;
      this.loads = 0;
    }

    /** Another worker may go on right after the second load of a step, as `later` scripts it. */
    @Override
    public ChunkWorker.State load() {
      ChunkWorker.State answer = stored;
      loads++;
      if (loads == 2 && step.has("later")) stored = stateOf(step.required("later"));
      return answer;
    }

    @Override
    public boolean commit(ChunkWorker.State expected, ChunkWorker.State next) throws Exception {
      if (!stored.equals(expected)) return false;
      stored = next;
      if (step.path("commit").asText("").equals("lost")) throw new Exception("the answer of the commit was lost");
      return true;
    }
  }
}
