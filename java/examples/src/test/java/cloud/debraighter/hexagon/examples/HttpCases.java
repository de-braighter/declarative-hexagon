package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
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
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shared cases of REST in conformance/http: requests to an application of a weave file and the answers that
 * every build must give. Each case starts the application anew, so it begins with an empty store.
 */
final class HttpCases {
  /** Starts the application of a weave file and gives its address; closing it stops the application. */
  interface Starter {
    /**
     * @param persons the file of the invented persons who may sign in, or null for an application without
     * @param mcp whether agents may come in at /mcp
     */
    Started start(Path weave, Path persons, boolean mcp) throws Exception;
  }

  interface Started extends AutoCloseable {
    URI uri();

    /** Where invented persons begin, such as /sign-in?key=…, or null without them. */
    default String start() {
      return null;
    }
  }

  static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/http");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
  /** The headers an answer records, besides its status and its body. */
  private static final List<String> RECORDED = List.of("Content-Type", "Allow", "X-Total-Count", "Cache-Control", "WWW-Authenticate", "Location",
      "Content-Security-Policy", "Content-Disposition", "Vary");
  /** The main part of a file of Word and of Excel. Its content is compared by conformance/documents/office-cases.json. */
  private static final Set<String> MAIN_PARTS = Set.of("word/document.xml", "xl/workbook.xml");
  private static final String OFFICE_TYPE = "application/vnd.openxmlformats-officedocument.";
  /** A created item's id, which the build chooses, stands in the answers as {1}, {2} and so on. */
  private static final String ID = "id";
  /** The time at which a build makes an entry of a history. It stands in the answers as {time}. */
  private static final String TIME = "\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z\"";
  /** The member of an answer that names the problems for which the application does not start. */
  private static final String REFUSED = "refused";
  private static final String PROBLEM = "- ";

  private HttpCases() {}

  /** @param write whether the answers are written, for a person to review, instead of compared */
  static Stream<DynamicTest> tests(Starter starter, boolean write) throws IOException {
    return tests(starter, write, "");
  }

  /** @param beginning how the names of the cases begin that run; the others are left out */
  static Stream<DynamicTest> tests(Starter starter, boolean write, String beginning) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false)
        .filter(testCase -> testCase.path("name").asText().startsWith(beginning)).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> run(starter, testCase, write)));
  }

  private static void run(Starter starter, JsonNode testCase, boolean write) throws Exception {
    JsonNode answers = answersOf(starter, testCase);
    Path file = CASES.resolve("answers").resolve(testCase.path("name").asText() + ".json");
    if (write) {
      Files.writeString(file, JSON.writeValueAsString(answers) + "\n");
      return;
    }
    JsonNode expected = JSON.readTree(file.toFile());
    if (expected.has(REFUSED) || answers.has(REFUSED)) {
      assertEquals(expected, answers);
      return;
    }
    for (int position = 0; position < expected.size(); position++) {
      JsonNode request = testCase.path("requests").path(position);
      assertEquals(comparable(expected.path(position), request), comparable(answers.path(position), request),
          () -> "request " + request);
    }
    assertEquals(expected.size(), answers.size());
  }

  /** The answers to the requests of a case, or the problems for which the application does not start. */
  private static JsonNode answersOf(Starter starter, JsonNode testCase) throws Exception {
    Path weave = ROOT.resolve(testCase.path("weave").asText());
    Path persons = testCase.has("persons") ? ROOT.resolve(testCase.path("persons").asText()) : null;
    boolean mcp = testCase.path("mcp").asBoolean(false);
    if (testCase.path("refused").asBoolean(false)) return refusalOf(starter, weave, persons, mcp);
    ArrayNode answers = JSON.createArrayNode();
    try (Started started = starter.start(weave, persons, mcp)) {
      List<String> ids = new ArrayList<>();
      String key = started.start() == null ? "" : started.start().replaceFirst(".*key=", "");
      for (JsonNode request : testCase.path("requests")) answers.add(answerOf(started.uri(), withKey(request, key), ids));
    }
    return answers;
  }

  /**
   * The problems that keep an application from starting, sorted, each as the start names it in a line of its own
   * that begins with "- ". The path of the weave file that heads them differs per machine, so it is left out.
   * A file that keeps the start from reading it is named in one line that begins with its path, which is cut to
   * the path in the repository.
   */
  private static JsonNode refusalOf(Starter starter, Path weave, Path persons, boolean mcp) throws Exception {
    try (Started started = starter.start(weave, persons, mcp)) {
      return JSON.createObjectNode().put(REFUSED, "the application started");
    } catch (IOException | RuntimeException refusal) {
      ArrayNode problems = JSON.createObjectNode().putArray(REFUSED);
      String text = String.valueOf(refusal.getMessage());
      text.lines().filter(line -> line.startsWith(PROBLEM)).map(line -> line.substring(PROBLEM.length())).sorted()
          .forEach(problems::add);
      String root = ROOT + "/";
      if (problems.isEmpty()) {
        text.lines().filter(line -> line.startsWith(root)).map(line -> line.substring(root.length())).forEach(problems::add);
      }
      return JSON.createObjectNode().set(REFUSED, problems);
    }
  }

  /** {key} in a header stands for the key of the invented persons, which differs per start. */
  private static JsonNode withKey(JsonNode request, String key) {
    if (!request.has("headers")) return request;
    ObjectNode copy = request.deepCopy();
    ObjectNode headers = copy.putObject("headers");
    request.path("headers").properties().forEach(header -> headers.put(header.getKey(), header.getValue().asText().replace("{key}", key)));
    return copy;
  }

  private static ObjectNode answerOf(URI base, JsonNode request, List<String> ids) throws IOException, InterruptedException {
    if (request.has("raw")) return RawRequests.answerOf(base, request.path("raw").asText(), JSON);
    return sentAnswerOf(base, request, ids);
  }

  private static String withIds(String text, List<String> ids) {
    for (int number = ids.size(); number > 0; number--) text = text.replace("{" + number + "}", ids.get(number - 1));
    return text;
  }

  private static ObjectNode sentAnswerOf(URI base, JsonNode request, List<String> ids) throws IOException, InterruptedException {
    String path = withIds(request.path("path").asText(), ids);
    JsonNode body = request.path("body");
    var builder = HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + path))
        .method(request.path("method").asText(),
            body.isMissingNode() ? BodyPublishers.noBody() : BodyPublishers.ofByteArray(bytesOf(request, ids)));
    if (!body.isMissingNode() && !request.path("headers").has("Content-Type")) builder.header("Content-Type", "application/json");
    request.path("headers").properties().forEach(header -> builder.header(header.getKey(), header.getValue().asText()));
    HttpResponse<byte[]> response = CLIENT.send(builder.build(), BodyHandlers.ofByteArray());
    String text = textOf(response);
    if (response.statusCode() == 201) rememberId(JSON.readTree(text), ids);
    if (request.path("ids").asBoolean(false)) JSON.readTree(text).forEach(item -> rememberId(item, ids));
    for (int number = 1; number <= ids.size(); number++) text = text.replace(ids.get(number - 1), "{" + number + "}");
    text = text.replaceAll(TIME, "\"{time}\"");
    ObjectNode answer = JSON.createObjectNode().put("status", response.statusCode());
    ObjectNode headers = answer.putObject("headers");
    for (String name : RECORDED) response.headers().firstValue(name).ifPresent(value -> headers.put(name, value));
    if (!text.isEmpty()) answer.put("body", text);
    return answer;
  }

  /** The body of an answer as text; a file of Word or Excel is a zip, so its main part is named instead. */
  private static String textOf(HttpResponse<byte[]> response) throws IOException {
    if (!response.headers().firstValue("Content-Type").orElse("").startsWith(OFFICE_TYPE)) return new String(response.body(), StandardCharsets.UTF_8);
    try (ZipInputStream file = new ZipInputStream(new ByteArrayInputStream(response.body()))) {
      for (ZipEntry part = file.getNextEntry(); part != null; part = file.getNextEntry()) {
        if (MAIN_PARTS.contains(part.getName())) return "a file with " + part.getName();
      }
    }
    return "a file without a main part";
  }

  /** A body as the case gives it: a text sent as UTF-8, or with "hex" bytes that are no UTF-8 at all. */
  private static byte[] bytesOf(JsonNode request, List<String> ids) {
    return request.path("hex").asBoolean(false)
        ? HexFormat.of().parseHex(request.path("body").asText())
        : withIds(request.path("body").asText(), ids).getBytes(StandardCharsets.UTF_8);
  }

  private static void rememberId(JsonNode item, List<String> ids) {
    String id = item.path(ID).asText();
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
      withoutWords(problem);
      copy.set("body", problem);
    }
    // An agent hears the problem twice, as text and as structured content; the structured one is compared.
    if (body instanceof ObjectNode said && said.path("result").path("structuredContent") instanceof ObjectNode problem
        && problem.has("detail")) {
      withoutWords(problem);
      ((ObjectNode) said.get("result")).remove("content");
      copy.set("body", said);
    }
    return copy;
  }

  private static void withoutWords(ObjectNode problem) {
    problem.remove("detail");
    problem.path("errors").forEach(error -> ((ObjectNode) error).remove("message"));
  }
}
