package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.batch.ChunkWorker;
import cloud.debraighter.hexagon.rules.ExactValues;
import cloud.debraighter.hexagon.sql.SqlChunkCheckpoint;
import cloud.debraighter.hexagon.sql.VersionedChunkSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;

/**
 * Runs one shared case of the stores of chunks on a database: the steps on a versioned source and a store of
 * checkpoints, and what each answers. A token is written as {token1}, {token2} and so on, in the order it first
 * appears, since the source makes them at random. A step names a token of a run as first, next or last, or as text.
 */
final class ChunkStoreCases {
  private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
  private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
  /** The largest revision that JSON of JavaScript reads exactly, 2^53 - 1; the cases stay at or below it. */
  private static final java.math.BigInteger LARGEST_EXACT = java.math.BigInteger.valueOf(9_007_199_254_740_991L);
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{token(\\d+)}");

  private final DataSource database;
  private final Map<String, VersionedChunkSource.Session> sessions = new HashMap<>();
  private final Map<String, SqlChunkCheckpoint> checkpoints = new HashMap<>();
  private final Map<String, ChunkWorker.Delivery> lastDeliveries = new HashMap<>();
  private final Map<String, String> placeholders = new LinkedHashMap<>();
  private VersionedChunkSource source;

  private ChunkStoreCases(DataSource database) {
    this.database = database;
  }

  /** The answers of the steps of one case, each in a fresh database. */
  static ArrayNode answersOf(DataSource database, JsonNode testCase) {
    var run = new ChunkStoreCases(database);
    ArrayNode answers = NODES.arrayNode();
    for (JsonNode step : testCase.required("steps")) answers.add(run.answerOf(step));
    return answers;
  }

  private JsonNode answerOf(JsonNode step) {
    try {
      return written(done(step));
    } catch (Exception failure) {
      return NODES.objectNode().put("refused", failure.getMessage());
    }
  }

  private JsonNode done(JsonNode step) throws Exception {
    String run = step.has("run") ? text(step, "run") : "";
    return switch (text(step, "do")) {
      case "put" -> {
        String id = text(step, "id");
        BigDecimal price = priceOf(text(step, "price"));
        source().put(id, price, Map.of("id", id, "price", price));
        yield NODES.textNode("ok");
      }
      case "remove" -> {
        source().remove(text(step, "id"));
        yield NODES.textNode("ok");
      }
      case "open" -> {
        // A new instance each time, as a process that starts again opens it.
        source = new VersionedChunkSource(database);
        var session = source.open(run);
        sessions.put(run, session);
        yield NODES.objectNode().put("first", session.first());
      }
      case "request" -> {
        var delivery = session(run).request(tokenOf(run, step), limitOf(step));
        lastDeliveries.put(run, delivery);
        yield NODES.objectNode().put("token", delivery.token()).put("items", ExactValues.encode(delivery.items()))
            .put("next", delivery.next());
      }
      case "finish" -> {
        session(run).finish(tokenOf(run, step));
        yield NODES.textNode("ok");
      }
      case "cancel" -> {
        session(run).cancel();
        yield NODES.textNode("ok");
      }
      case "collect" -> NODES.numberNode(source().collect());
      case "checkpoint" -> {
        checkpoints.put(run, new SqlChunkCheckpoint(database, run, tokenOf(run, step)));
        yield NODES.textNode("ok");
      }
      case "load" -> stateNode(checkpoint(run).load());
      case "commit" -> NODES.booleanNode(checkpoint(run).commit(stateOf(run, step.path("expected")), stateOf(run, step.path("next"))));
      default -> throw new IllegalArgumentException("unknown step " + step.path("do").asText());
    };
  }

  private VersionedChunkSource source() throws Exception {
    if (source == null) source = new VersionedChunkSource(database);
    return source;
  }

  private VersionedChunkSource.Session session(String run) {
    var session = sessions.get(run);
    if (session == null) throw new IllegalArgumentException("the case has not opened " + run);
    return session;
  }

  private SqlChunkCheckpoint checkpoint(String run) {
    var checkpoint = checkpoints.get(run);
    if (checkpoint == null) throw new IllegalArgumentException("the case has no checkpoints of " + run);
    return checkpoint;
  }

  /** The token that a step names: of the run's first, last or next delivery, or a text with its placeholders. */
  private String tokenOf(String run, JsonNode step) {
    var last = lastDeliveries.get(run);
    String named = text(step, "token");
    return switch (named) {
      case "first" -> session(run).first();
      case "last" -> last == null ? "none" : last.token();
      case "next" -> last == null || last.next() == null ? "none" : last.next();
      default -> realOf(named);
    };
  }

  private ChunkWorker.State stateOf(String run, JsonNode state) {
    String checkpoint = state.path("checkpoint").isTextual() ? state.path("checkpoint").asText() : null;
    String result = state.path("result").isTextual() ? state.path("result").asText() : null;
    JsonNode revision = state.path("revision");
    if (!revision.isIntegralNumber() || revision.bigIntegerValue().abs().compareTo(LARGEST_EXACT) > 0) throw malformed();
    ChunkWorker.Phase phase = Arrays.stream(ChunkWorker.Phase.values()).filter(known -> known.name().equals(state.path("phase").asText()))
        .findFirst().orElseThrow(ChunkStoreCases::malformed);
    return new ChunkWorker.State(revision.asLong(), phase, tokenOf(run, state), checkpoint, result);
  }

  /** A member that a case must write as a text. */
  private static String text(JsonNode step, String member) {
    if (!step.path(member).isTextual()) throw malformed();
    return step.path(member).asText();
  }

  private static int limitOf(JsonNode step) {
    if (!step.path("limit").isIntegralNumber() || !step.path("limit").canConvertToInt()) throw malformed();
    return step.path("limit").asInt();
  }

  /** The price of a case, or the store's own refusal for a text that is no decimal. */
  private static BigDecimal priceOf(String text) {
    try {
      return new BigDecimal(text);
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("invalid price");
    }
  }

  private static IllegalArgumentException malformed() {
    return new IllegalArgumentException("malformed case");
  }

  private static ObjectNode stateNode(ChunkWorker.State state) {
    return NODES.objectNode().put("revision", state.revision()).put("phase", state.phase().name())
        .put("token", state.token()).put("checkpoint", state.checkpoint()).put("result", state.result());
  }

  /** The answer with each token as its placeholder. */
  private JsonNode written(JsonNode answer) {
    if (answer.isTextual()) return NODES.textNode(placeholdersIn(answer.asText()));
    if (!answer.isObject()) return answer;
    ObjectNode written = NODES.objectNode();
    answer.fields().forEachRemaining(member -> written.set(member.getKey(), written(member.getValue())));
    return written;
  }

  private String placeholdersIn(String text) {
    return TOKEN.matcher(text).replaceAll(found -> Matcher.quoteReplacement(
        placeholders.computeIfAbsent(found.group(), real -> "{token" + (placeholders.size() + 1) + "}")));
  }

  private String realOf(String text) {
    return PLACEHOLDER.matcher(text).replaceAll(found -> Matcher.quoteReplacement(placeholders.entrySet().stream()
        .filter(entry -> entry.getValue().equals(found.group())).map(Map.Entry::getKey).findFirst().orElse(found.group())));
  }
}
