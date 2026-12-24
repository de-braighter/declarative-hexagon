package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shared cases of messages in conformance/messages: messages published to an application and requests sent to
 * it, with what each step answers, what the application published meanwhile and what its receivers could not handle.
 * Each case starts the application anew with a broker of its own.
 */
final class MessageCases {
  /** Starts the application of a weave file on a broker and gives its address; closing it stops the application. */
  interface Starter {
    HttpCases.Started start(Path weave, InMemoryBroker broker) throws Exception;
  }

  private static final Path CASES = HttpCases.ROOT.resolve("conformance/messages");
  private static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
  private static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
  private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  /** An id that the build chose for an item that came without one, which differs per run. */
  private static final Pattern CHOSEN_ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
  private static final Duration TIME_TO_ANSWER = Duration.ofSeconds(30);
  private static final String WORDS = "words";
  private static final String FAILURES = "failures";
  private static final String BODY = "body";

  private MessageCases() {}

  /** @param write whether the answers are written, for a person to review, instead of compared */
  static Stream<DynamicTest> tests(Starter starter, boolean write) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> run(starter, testCase, write)));
  }

  private static void run(Starter starter, JsonNode testCase, boolean write) throws Exception {
    ArrayNode answers = answersOf(starter, testCase);
    Path file = CASES.resolve("answers").resolve(testCase.path("name").asText() + ".json");
    if (write) {
      Files.writeString(file, PRETTY.writeValueAsString(answers) + "\n");
      return;
    }
    JsonNode expected = JSON.readTree(file.toFile());
    boolean words = testCase.path(WORDS).asBoolean(true);
    for (int position = 0; position < expected.size(); position++) {
      JsonNode step = testCase.path("steps").path(position);
      assertEquals(comparable(expected.path(position), words), comparable(answers.path(position), words), () -> "step " + step);
    }
    assertEquals(expected.size(), answers.size());
  }

  private static ArrayNode answersOf(Starter starter, JsonNode testCase) throws Exception {
    Path weave = HttpCases.ROOT.resolve(testCase.path("weave").asText());
    List<String> channels = channelsOf(weave);
    InMemoryBroker broker = new InMemoryBroker();
    ArrayNode answers = JSON.createArrayNode();
    List<String> ids = new ArrayList<>();
    try (HttpCases.Started started = starter.start(weave, broker)) {
      for (JsonNode step : testCase.path("steps")) answers.add(answerOf(started.uri(), broker, channels, step, ids));
    }
    return answers;
  }

  private static ObjectNode answerOf(URI base, InMemoryBroker broker, List<String> channels, JsonNode step, List<String> ids)
      throws Exception {
    int failuresBefore = broker.failures().size();
    List<Integer> publishedBefore = channels.stream().map(channel -> broker.published(channel).size()).toList();
    ObjectNode answer = JSON.createObjectNode();
    if (step.has("publish")) {
      broker.publish(step.path("publish").asText(), (ObjectNode) JSON.readTree(withIds(JSON.writeValueAsString(step.path("payload")), ids)));
    } else {
      answer.setAll(requested(base, step.path("request"), ids));
    }
    ObjectNode published = answer.putObject("published");
    for (int index = 0; index < channels.size(); index++) {
      List<ObjectNode> sent = broker.published(channels.get(index));
      ArrayNode texts = JSON.createArrayNode();
      for (ObjectNode message : sent.subList(publishedBefore.get(index), sent.size())) texts.add(withoutIds(JSON.writeValueAsString(message), ids));
      if (!texts.isEmpty()) published.set(channels.get(index), texts);
    }
    ArrayNode failures = answer.putArray(FAILURES);
    broker.failures().subList(failuresBefore, broker.failures().size()).forEach(failure -> failures.add(withoutIds(failure, ids)));
    return answer;
  }

  private static ObjectNode requested(URI base, JsonNode request, List<String> ids) throws Exception {
    HttpRequest sent = HttpRequest.newBuilder(base.resolve(withIds(request.path("path").asText(), ids)))
        .header("Content-Type", "application/json").timeout(TIME_TO_ANSWER)
        .method(request.path("method").asText(), BodyPublishers.ofString(withIds(request.path(BODY).asText(), ids))).build();
    HttpResponse<String> answer = CLIENT.send(sent, BodyHandlers.ofString());
    if (answer.statusCode() == 201) ids.add(JSON.readTree(answer.body()).path("id").asText());
    ObjectNode recorded = JSON.createObjectNode().put("status", answer.statusCode());
    return recorded.put(BODY, withoutIds(answer.body(), ids));
  }

  /** {n} in a case stands for the id of the n-th item that a request created, counted from 0. */
  private static String withIds(String text, List<String> ids) {
    for (int index = 0; index < ids.size(); index++) text = text.replace("{" + index + "}", ids.get(index));
    return text;
  }

  private static String withoutIds(String text, List<String> ids) {
    for (int index = 0; index < ids.size(); index++) text = text.replace(ids.get(index), "{" + index + "}");
    return CHOSEN_ID.matcher(text).replaceAll("{chosen}");
  }

  /**
   * Without words, a failure keeps its channels, up to the words of the problem, and a problem keeps its status: two
   * validators word a mistake differently. A failure of the bridge to a process names no channel, so it never passes.
   */
  private static JsonNode comparable(JsonNode answer, boolean words) {
    if (words) return answer;
    ObjectNode copy = answer.deepCopy();
    ArrayNode channels = copy.putArray(FAILURES);
    answer.path(FAILURES).forEach(failure -> channels.add(channelsOf(failure.asText())));
    if (copy.path("status").asInt() >= 400) copy.remove(BODY);
    return copy;
  }

  /** The channel of the receiver and, where a send failed, the channel it failed on: "note.changed: note.tagged". */
  private static String channelsOf(String failure) {
    if (failure.contains(NodeBroker.BRIDGE)) return failure;
    String[] parts = failure.split(": ", 3);
    boolean sendFailed = parts.length == 3 && parts[1].matches("[a-z][a-z0-9.-]*");
    return sendFailed ? parts[0] + ": " + parts[1] : parts[0];
  }

  /** The addresses of every channel of the weave file's AsyncAPI contract. */
  private static List<String> channelsOf(Path weave) throws IOException {
    YAMLMapper yaml = new YAMLMapper();
    Path asyncapi = weave.resolveSibling(yaml.readTree(weave.toFile()).path("asyncapi").asText());
    List<String> addresses = new ArrayList<>();
    yaml.readTree(asyncapi.toFile()).path("channels").forEach(channel -> addresses.add(channel.path("address").asText()));
    return addresses.stream().sorted().toList();
  }
}
