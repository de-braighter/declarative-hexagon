package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TasksTest extends TasksSuite {
  private static final Path TASKS = Path.of("../../example/tasks");

  /** An action that leaves the state as it is. */
  private static final String NOTE = """
        /tasks/{id}/note:
          parameters: [ { $ref: "#/components/parameters/id" } ]
          post:
            requestBody:
              required: true
              content: { application/json: { schema: { type: object, required: [text], properties: { text: { type: string } } } } }
            responses: { "200": { $ref: "#/components/responses/Task" } }
      """;

  private Server server;

  private static JdbcDataSource database() {
    JdbcDataSource database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    return database;
  }

  private static Registry registry(JdbcDataSource database) {
    return new Registry(RestDelegate.aspect(), CrudDelegate.aspect(), ApprovalDelegate.aspect(),
        SqlStoreDelegate.aspect(database), meeting());
  }

  @Override
  URI start(Path weave) throws Exception {
    server = new Server(0, Weaver.weave(weave, registry(database())));
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }

  @Test
  void tasksFromBeforeTheProtectionGetATagToo() throws Exception {
    JdbcDataSource database = database();
    try (var connection = database.getConnection()) {
      connection.createStatement().execute(
          "create table \"tasks\" (\"id\" varchar primary key, \"title\" varchar, \"status\" varchar)");
      connection.createStatement().execute("insert into \"tasks\" values ('1', 'Old', 'open')");
    }
    try (Server old = new Server(0, Weaver.weave(TASKS.resolve("weave.yaml"), registry(database)))) {
      Http http = new Http(old.uri());
      String tag = http.send("GET", "/tasks/1", "").headers().firstValue("ETag").orElseThrow();
      assertEquals(200, http.send("PUT", "/tasks/1", "{\"title\":\"New\"}", "If-Match", tag).status());
      assertEquals(412, http.send("PUT", "/tasks/1", "{\"title\":\"New\"}", "If-Match", tag).status());
    }
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "headers: { ETag: { $ref: \"#/components/headers/tag\" } } | headers: {} | If-Match needs an ETag",
      "Task: { description: OK, | Task: { description: OK, headers: { ETag: {} }, | only reading one item answers an ETag",
      "If-Match, in: header, required: true | If-Match, in: header | If-Match must be required",
      "If-Match, in: header, required: true, schema: { type: string } | If-Match, in: header, required: true, schema: { type: string, enum: ['*'] } | the schema of If-Match must be",
      "name: If-Match | name: If-None-Match | parameter 'If-None-Match' is not supported",
      "title: { type: string, minLength: 1, maxLength: 200 } | __hexagon_revision: { type: string } | column '__hexagon_revision' is reserved"})
  void aMistakeInTheContractIsReported(String correct, String wrong, String message, @TempDir Path directory) throws Exception {
    String contract = Files.readString(TASKS.resolve("openapi.yaml"));
    assertTrue(contract.contains(correct));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(correct, wrong));
    Path weave = Files.copy(TASKS.resolve("weave.yaml"), directory.resolve("weave.yaml"));
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, registry(database())));
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  /** One change without the condition is enough to overwrite what somebody else has done. */
  @Test
  void aForgottenConditionIsReported(@TempDir Path directory) throws Exception {
    String contract = Files.readString(TASKS.resolve("openapi.yaml"));
    int finish = contract.indexOf("/tasks/{id}/finish:");
    String condition = "      parameters: [ { $ref: \"#/components/parameters/ifMatch\" } ]\n";
    assertTrue(finish > 0 && contract.indexOf(condition, finish) > 0);
    Files.writeString(directory.resolve("openapi.yaml"),
        contract.substring(0, finish) + contract.substring(finish).replace(condition, ""));
    Path weave = Files.copy(TASKS.resolve("weave.yaml"), directory.resolve("weave.yaml"));
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, registry(database())));
    assertTrue(error.getMessage().contains("/tasks: If-Match is missing for [finish]"), error::getMessage);
  }

  /**
   * Without tags the later one of two updates still wins. But nobody undoes what an action has confirmed,
   * even if the state is the same as before, and an action does not undo an update.
   */
  @ParameterizedTest
  @CsvSource({"update, note, 409, First, open, done well", "note, update, 409, Second, open, ", "finish, update, 409, Second, open, ",
      "update, finish, 409, First, done, ", "update, update, 200, Second, open, ", "update, delete, 404, , , ",
      "finish, delete, 404, , , "})
  void withoutTagsNothingConfirmedIsUndone(
      String slow, String fast, int answer, String title, String status, String note, @TempDir Path directory) throws Exception {
    String condition = "      parameters: [ { $ref: \"#/components/parameters/ifMatch\" } ]\n";
    String contract = Files.readString(TASKS.resolve("openapi.yaml")).replace(condition, "")
        .replace("headers: { ETag: { $ref: \"#/components/headers/tag\" } }", "")
        .replace("        status: {", "        note: { type: string, readOnly: true }\n        status: {")
        .replace("\ncomponents:", NOTE + "\ncomponents:");
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), Files.readString(TASKS.resolve("weave.yaml"))
        .replace("to: done } }", "to: done }, note: { from: open, to: open, set: { note: text } } }")
        + "    hooks: { driven.beforeUpdate: meanwhile }\n");
    AtomicReference<Callable<Integer>> meanwhile = new AtomicReference<>();
    Registry registry = registry(database()).hook("meanwhile", Object.class, Object.class, call -> {
      Callable<Integer> other = meanwhile.getAndSet(null);
      if (other == null) return;
      try {
        assertTrue(other.call() < 300);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });
    try (Server plain = new Server(0, Weaver.weave(weave, registry))) {
      Http http = new Http(plain.uri());
      String task = "/tasks/" + http.send("POST", "/tasks", "{\"title\":\"First\"}").body().path("id").asText();
      meanwhile.set(() -> change(http, task, fast, "Second"));
      assertEquals(answer, change(http, task, slow, slow.equals(fast) ? "Second" : "Third"));
      var stored = http.send("GET", task, "").body();
      assertEquals(title, stored.path("title").asText(null));
      assertEquals(answer == 404 ? "404" : status, stored.path("status").asText());
      assertEquals(note, stored.path("note").asText(null));
    }
  }

  private static int change(Http http, String task, String how, String title) throws Exception {
    return switch (how) {
      case "update" -> http.send("PUT", task, "{\"title\":\"" + title + "\"}").status();
      case "delete" -> http.send("DELETE", task, "").status();
      case "note" -> http.send("POST", task + "/note", "{\"text\":\"done well\"}").status();
      default -> http.send("POST", task + "/" + how, "").status();
    };
  }

  /** Parts of the application's own have to say that they compare, or the application does not start. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "driven: own | keeps revisions", "usecase: own | needs the driving adapter", "driving: own | needs the driving adapter"})
  void anOwnPartCannotDropTheCondition(String part, String message, @TempDir Path directory) throws Exception {
    Files.copy(TASKS.resolve("openapi.yaml"), directory.resolve("openapi.yaml"));
    Path weave = Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(TASKS.resolve("weave.yaml")) + "    " + part + "\n");
    Registry registry = registry(database()).driven("own", resource -> null).useCase("own", CrudDelegate::new)
        .driving("own", RestDelegate::new);
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, registry));
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }
}
