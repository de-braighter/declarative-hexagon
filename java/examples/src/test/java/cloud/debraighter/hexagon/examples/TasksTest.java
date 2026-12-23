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
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TasksTest extends TasksSuite {
  private static final Path TASKS = Path.of("../../example/tasks");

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
      "name: If-Match | name: If-None-Match | parameter 'If-None-Match' is not supported",
      "title: { type: string, minLength: 1 } | __hexagon_revision: { type: string } | column '__hexagon_revision' is reserved"})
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
