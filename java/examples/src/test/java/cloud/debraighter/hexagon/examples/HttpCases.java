package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shared cases of REST in conformance/http: requests to an application of a weave file and the answers that
 * every build must give. Each case starts the application anew, so it begins with an empty store.
 */
final class HttpCases {
  /** Starts the application of a weave file and gives its address; closing it stops the application. */
  interface Starter {
    Started start(Path weave) throws Exception;
  }

  interface Started extends AutoCloseable {
    URI uri();
  }

  static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/http");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
  /** The headers an answer records, besides its status and its body. */
  private static final List<String> RECORDED = List.of("Content-Type", "Allow", "X-Total-Count", "Cache-Control", "WWW-Authenticate");
  /** A created item's id, which the build chooses, stands in the answers as {1}, {2} and so on. */
  private static final String ID = "id";

  private HttpCases() {}

  /** @param write whether the answers are written, for a person to review, instead of compared */
  static Stream<DynamicTest> tests(Starter starter, boolean write) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> run(starter, testCase, write)));
  }

  private static void run(Starter starter, JsonNode testCase, boolean write) throws Exception {
    ArrayNode answers = JSON.createArrayNode();
    try (Started started = starter.start(ROOT.resolve(testCase.path("weave").asText()))) {
      List<String> ids = new ArrayList<>();
      for (JsonNode request : testCase.path("requests")) answers.add(answerOf(started.uri(), request, ids));
    }
    Path file = CASES.resolve("answers").resolve(testCase.path("name").asText() + ".json");
    if (write) {
      Files.writeString(file, JSON.writeValueAsString(answers) + "\n");
      return;
    }
    JsonNode expected = JSON.readTree(file.toFile());
    for (int position = 0; position < expected.size(); position++) {
      JsonNode request = testCase.path("requests").path(position);
      assertEquals(comparable(expected.path(position), request), comparable(answers.path(position), request),
          () -> "request " + request);
    }
    assertEquals(expected.size(), answers.size());
  }

  private static ObjectNode answerOf(URI base, JsonNode request, List<String> ids) throws IOException, InterruptedException {
    String path = request.path("path").asText();
    for (int number = ids.size(); number > 0; number--) path = path.replace("{" + number + "}", ids.get(number - 1));
    JsonNode body = request.path("body");
    var builder = HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + path))
        .method(request.path("method").asText(),
            body.isMissingNode() ? BodyPublishers.noBody() : BodyPublishers.ofString(body.asText(), StandardCharsets.UTF_8));
    if (!body.isMissingNode() && !request.path("headers").has("Content-Type")) builder.header("Content-Type", "application/json");
    request.path("headers").properties().forEach(header -> builder.header(header.getKey(), header.getValue().asText()));
    HttpResponse<String> response = CLIENT.send(builder.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
    String text = response.body();
    if (response.statusCode() == 201) rememberId(text, ids);
    for (int number = 1; number <= ids.size(); number++) text = text.replace(ids.get(number - 1), "{" + number + "}");
    ObjectNode answer = JSON.createObjectNode().put("status", response.statusCode());
    ObjectNode headers = answer.putObject("headers");
    for (String name : RECORDED) response.headers().firstValue(name).ifPresent(value -> headers.put(name, value));
    if (!text.isEmpty()) answer.put("body", text);
    return answer;
  }

  private static void rememberId(String text, List<String> ids) throws IOException {
    String id = JSON.readTree(text).path(ID).asText();
    if (!id.isEmpty() && !ids.contains(id)) ids.add(id);
  }

  /**
   * The answer as far as both builds can give it alike. Where the request says that the words of a validator do
   * not count, a problem keeps its status and the properties of its errors, but not their words.
   */
  private static JsonNode comparable(JsonNode answer, JsonNode request) throws IOException {
    if (request.path("words").asBoolean(true) || !answer.has("body")) return answer;
    ObjectNode copy = answer.deepCopy();
    JsonNode body = JSON.readTree(copy.path("body").asText());
    if (body instanceof ObjectNode problem && problem.has("detail")) {
      problem.remove("detail");
      problem.path("errors").forEach(error -> ((ObjectNode) error).remove("message"));
      copy.set("body", problem);
    }
    return copy;
  }
}
