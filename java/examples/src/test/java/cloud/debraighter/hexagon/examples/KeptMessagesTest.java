package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.messages.ProcessBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Messages kept beside the items, by the cases that kept-messages.test.ts asks the Node.js build. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
class KeptMessagesTest {
  private static final Path FOLDER = Path.of("../../conformance/messages");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Duration PATIENCE = Duration.ofSeconds(15);
  private static final long LOOK_MILLISECONDS = 50;

  private final HttpClient client = HttpClient.newHttpClient();

  static Stream<Arguments> cases() throws Exception {
    JsonNode cases = JSON.readTree(FOLDER.resolve("kept.json").toFile()).path("cases");
    return StreamSupport.stream(cases.spliterator(), false).map(one -> Arguments.of(one.path("name").asText(), one.path("steps")));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("cases")
  void plays(String name, JsonNode steps) throws Exception {
    String address = Postgres.schema();
    try (Server server = Start.start(FOLDER.resolve("fixtures/parcels/weave.yaml"), 0, address, new ProcessBroker(said -> {}));
        Connection tables = DriverManager.getConnection(address)) {
      for (JsonNode step : steps) take(step, server.uri(), tables);
    }
  }

  private void take(JsonNode step, URI uri, Connection tables) throws Exception {
    if (step.has("request")) {
      JsonNode request = step.path("request");
      HttpRequest sent = HttpRequest.newBuilder(uri.resolve(request.path("path").asText())).header("Content-Type", "application/json")
          .method(request.path("method").asText(), request.has("body") ? BodyPublishers.ofString(request.path("body").toString())
              : BodyPublishers.noBody()).build();
      var answer = client.send(sent, BodyHandlers.ofString());
      assertEquals(step.path("status").asInt(), answer.statusCode(), answer.body());
    }
    if (step.has("kept")) keep(step.path("kept"), tables);
    if (step.has("now")) assertEquals(texts(step.path("now").path("articles")), articles(uri, step.path("now")));
    if (step.has("soon")) soon(texts(step.path("soon").path("articles")), () -> articles(uri, step.path("soon")));
    if (step.has("waiting")) {
      soon(List.of(step.path("waiting").path("count").asText()), () -> column(tables,
          "select count(*) from \"__hexagon_outbox\" where channel = ?", step.path("waiting").path("channel").asText()));
    }
    if (step.has("tried")) {
      soon(List.of(step.path("tried").path("times").asText()), () -> column(tables,
          "select attempts from \"__hexagon_outbox\" where id = ?", step.path("tried").path("id").asText()));
    }
    if (step.has("due")) execute(tables, "update \"__hexagon_outbox\" set due = now()");
    if (step.has("setAside")) {
      soon(texts(step.path("setAside")), () -> column(tables,
          "select receiver || ' ' || id from \"__hexagon_set_aside\" order by id"));
    }
    if (step.has("withoutOutbox")) execute(tables, "drop table \"__hexagon_outbox\"");
  }

  private static void keep(JsonNode message, Connection tables) throws SQLException {
    try (var insert = tables.prepareStatement(
        "insert into \"__hexagon_outbox\" (id, channel, payload, attempts, due) values (?, ?, ?, ?, now())")) {
      insert.setString(1, message.path("id").asText());
      insert.setString(2, message.path("channel").asText());
      insert.setString(3, message.path("payload").toString());
      insert.setInt(4, message.path("attempts").asInt());
      insert.execute();
    }
  }

  private static void execute(Connection tables, String sql) throws SQLException {
    try (var statement = tables.createStatement()) {
      statement.execute(sql);
    }
  }

  private static List<String> column(Connection tables, String sql, String... values) throws SQLException {
    List<String> texts = new ArrayList<>();
    try (var query = tables.prepareStatement(sql)) {
      for (int i = 0; i < values.length; i++) query.setString(i + 1, values[i]);
      try (var rows = query.executeQuery()) {
        while (rows.next()) texts.add(rows.getString(1));
      }
    }
    return texts;
  }

  private List<String> articles(URI uri, JsonNode asked) throws Exception {
    var answer = client.send(HttpRequest.newBuilder(uri.resolve(asked.path("path").asText())).build(), BodyHandlers.ofString());
    return StreamSupport.stream(JSON.readTree(answer.body()).spliterator(), false)
        .map(item -> item.path("article").asText() + " " + item.path("status").asText()).toList();
  }

  private static List<String> texts(JsonNode list) {
    return StreamSupport.stream(list.spliterator(), false).map(JsonNode::asText).toList();
  }

  /** Looks again and again until the answer is the expected one, or until the patience ends. */
  private static void soon(List<String> expected, Callable<List<String>> answer) throws Exception {
    long end = System.nanoTime() + PATIENCE.toNanos();
    while (System.nanoTime() < end && !answer.call().equals(expected)) Thread.sleep(LOOK_MILLISECONDS);
    assertEquals(expected, answer.call());
  }
}
