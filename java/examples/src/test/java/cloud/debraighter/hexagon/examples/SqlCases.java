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
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shared cases of the SQL store in conformance/sql: an application started on a schema of its own in PostgreSQL,
 * the requests sent to it, the tables and the record it has made, and what a second start on the same schema finds.
 * The second start may be one of the other build, so either build starts on a database that the other made.
 */
final class SqlCases {
  /** Starts the application of a weave file on a database, named by its JDBC address; closing it stops it. */
  interface Starter {
    HttpCases.Started start(Path weave, String address) throws Exception;
  }

  /** A started application that tells what its start said of the data, such as a column that the contract gave up. */
  interface Saying {
    List<String> said();
  }

  private static final Path CASES = HttpCases.ROOT.resolve("conformance/sql");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final ObjectMapper PRETTY = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final HttpClient CLIENT = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
  /** A text that the build chose, such as an id or a revision, which differs per run. */
  private static final Pattern CHOSEN = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
  private static final Duration TIME_TO_ANSWER = Duration.ofSeconds(30);
  private static final String PROBLEM = "- ";
  private static final String BODY = "body";

  private SqlCases() {}

  /**
   * @param first starts the application first
   * @param then starts it again where a case says restart
   * @param write whether the answers are written, for a person to review, instead of compared
   */
  static Stream<DynamicTest> tests(Starter first, Starter then, boolean write) throws IOException {
    return tests(first, then, write, false);
  }

  /**
   * @param skipsJavaOnly whether a case that names an issue in {@code javaOnlyUntil} is skipped, since the Node.js
   *     build cannot run it until that issue is done
   */
  static Stream<DynamicTest> tests(Starter first, Starter then, boolean write, boolean skipsJavaOnly) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> {
          Assumptions.assumeFalse(skipsJavaOnly && testCase.has("javaOnlyUntil"),
              "The Node.js build runs this case once " + testCase.path("javaOnlyUntil").asText() + " is done");
          run(first, then, testCase, write);
        }));
  }

  private static void run(Starter first, Starter then, JsonNode testCase, boolean write) throws Exception {
    ArrayNode answers = answersOf(first, then, testCase);
    Path file = CASES.resolve("answers").resolve(testCase.path("name").asText() + ".json");
    if (write) {
      Files.writeString(file, PRETTY.writeValueAsString(answers) + "\n");
      return;
    }
    JsonNode expected = JSON.readTree(file.toFile());
    for (int position = 0; position < expected.size(); position++) {
      // The first answer is that of the start, before the first step.
      JsonNode step = position == 0 ? JSON.createObjectNode().put("start", true) : testCase.path("steps").path(position - 1);
      assertEquals(expected.path(position), answers.path(position), () -> "step " + step);
    }
    assertEquals(expected.size(), answers.size());
  }

  private static final String SCHEMA_SETTING = "currentSchema=";

  private static ArrayNode answersOf(Starter first, Starter then, JsonNode testCase) throws Exception {
    Path weave = HttpCases.ROOT.resolve(testCase.path("weave").asText());
    String made = Postgres.schema();
    String schema = made.substring(made.lastIndexOf(SCHEMA_SETTING) + SCHEMA_SETTING.length());
    String address = addressOf(testCase, made, schema);
    for (JsonNode statement : testCase.path("setup")) execute(address, statement.asText().replace(SCHEMA, schema));
    ArrayNode answers = JSON.createArrayNode();
    Seen seen = new Seen(new ArrayList<>(), new ArrayList<>());
    HttpCases.Started started = startedOrRefusal(first, weave, address, answers, schema);
    List<HttpCases.Started> beside = new ArrayList<>();
    try {
      for (JsonNode step : testCase.path("steps")) {
        if (step.has("restart") || step.has("start") && !step.path("beside").asBoolean()) {
          if (started != null) started.close();
          // start names another version of the application, which starts on the same schema.
          Path next = step.has("start") ? HttpCases.ROOT.resolve(step.path("start").asText()) : weave;
          started = startedOrRefusal(then, next, address, answers, schema);
        } else if (step.has("start")) {
          // beside starts another instance while the one before still runs; its requests go to it.
          if (started != null) beside.add(started);
          started = startedOrRefusal(then, HttpCases.ROOT.resolve(step.path("start").asText()), address, answers, schema);
        } else if (step.has("sql")) {
          execute(address, step.path("sql").asText());
        } else if (step.has("tables")) {
          // true names the schema of the application, a name such as b.c the schema of that part.
          answers.add(SqlTables.of(address, step.path("tables").isTextual() ? step.path("tables").asText() : null));
        } else if (step.has("endIdleConnections")) {
          SqlTables.endIdleConnections(made);
        } else if (started != null) {
          answers.add(requested(started.uri(), step.path("request"), seen));
        }
      }
    } finally {
      if (started != null) started.close();
      for (HttpCases.Started other : beside) other.close();
    }
    return answers;
  }

  /** {schema} in a statement of the setup and in a refusal stands for the schema that the case works in. */
  private static final String SCHEMA = "{schema}";

  /**
   * The address that the application gets. PostgreSQL folds a name of currentSchema without quotes to lower case,
   * so the application works in the same schema; a name in quotes it keeps, so that schema is made first.
   */
  private static String addressOf(JsonNode testCase, String made, String schema) throws SQLException {
    if (testCase.path("schemaInCapitals").asBoolean()) return inCapitals(made);
    if (testCase.path("schemaMissing").asBoolean()) return made + "_gone";
    if (!testCase.path("schemaQuoted").asBoolean()) return made;
    String quoted = schema.toUpperCase(java.util.Locale.ROOT);
    execute(made, "create schema \"" + quoted + "\"");
    return made.substring(0, made.lastIndexOf(SCHEMA_SETTING) + SCHEMA_SETTING.length()) + "%22" + quoted + "%22";
  }

  private static String inCapitals(String address) {
    int schema = address.lastIndexOf(SCHEMA_SETTING) + SCHEMA_SETTING.length();
    return address.substring(0, schema) + address.substring(schema).toUpperCase(java.util.Locale.ROOT);
  }

  /** The application, or null after the answer that names the problems for which it does not start. */
  private static HttpCases.Started startedOrRefusal(Starter starter, Path weave, String address, ArrayNode answers, String schema)
      throws Exception {
    try {
      HttpCases.Started started = starter.start(weave, address);
      ObjectNode answer = answers.addObject().put("started", true);
      if (started instanceof Saying saying && !saying.said().isEmpty()) {
        ArrayNode said = answer.putArray("said");
        saying.said().forEach(line -> said.add(line.replace(schema, SCHEMA)));
      }
      return started;
    } catch (IOException | RuntimeException refusal) {
      ArrayNode problems = answers.addObject().putArray("refused");
      String text = String.valueOf(refusal.getMessage()).replace(schema, SCHEMA)
          .replace(schema.toUpperCase(java.util.Locale.ROOT), SCHEMA);
      List<String> listed = text.lines().filter(line -> line.startsWith(PROBLEM)).map(line -> line.substring(PROBLEM.length())).sorted().toList();
      // A refusal of the database itself is one line: the message of the Java build, the last line of the process.
      (listed.isEmpty() ? text.lines().reduce((one, other) -> other).stream().toList() : listed).forEach(problems::add);
      return null;
    }
  }

  /** The ids of the items that requests created, and the tags that answers gave, in their order. */
  private record Seen(List<String> ids, List<String> tags) {}

  private static ObjectNode requested(URI base, JsonNode request, Seen seen) throws Exception {
    List<String> ids = seen.ids();
    JsonNode body = request.path(BODY);
    var builder = HttpRequest.newBuilder(base.resolve(withIds(request.path("path").asText(), ids))).timeout(TIME_TO_ANSWER)
        .method(request.path("method").asText(),
            body.isMissingNode() ? BodyPublishers.noBody() : BodyPublishers.ofString(withIds(body.asText(), ids)));
    if (!body.isMissingNode()) builder.header("Content-Type", "application/json");
    request.path("headers").properties().forEach(header -> builder.header(header.getKey(),
        withIds(header.getValue().asText(), ids).replace("{etag}", seen.tags().isEmpty() ? "" : seen.tags().getLast())));
    HttpResponse<String> answer = CLIENT.send(builder.build(), BodyHandlers.ofString());
    if (answer.statusCode() == 201) ids.add(JSON.readTree(answer.body()).path("id").asText());
    ObjectNode recorded = JSON.createObjectNode().put("status", answer.statusCode());
    answer.headers().firstValue("ETag").ifPresent(tag -> {
      seen.tags().add(tag);
      recorded.put("etag", withoutIds(tag, ids));
    });
    answer.headers().firstValue("X-Total-Count").ifPresent(total -> recorded.put("total", total));
    return answer.body().isEmpty() ? recorded : recorded.put(BODY, withoutIds(answer.body(), ids));
  }

  /** {n} in a case stands for the id of the n-th item that a request created, counted from 0; {etag} in a header for the last tag. */
  private static String withIds(String text, List<String> ids) {
    for (int index = 0; index < ids.size(); index++) text = text.replace("{" + index + "}", ids.get(index));
    return text;
  }

  private static String withoutIds(String text, List<String> ids) {
    for (int index = 0; index < ids.size(); index++) text = text.replace(ids.get(index), "{" + index + "}");
    return CHOSEN.matcher(text).replaceAll("{chosen}");
  }

  static void execute(String address, String sql) throws SQLException {
    try (var connection = DriverManager.getConnection(address); var statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
