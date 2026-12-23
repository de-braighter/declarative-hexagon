package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The contract says who may do what, and every person gets exactly that. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class ExpensesSuite {
  static final Path EXPENSES = Path.of("../../example/expenses");
  private static final String EXPENSE = "{\"title\":\"Train\",\"amount\":12.5}";

  /** Who acted, as the hooks have seen it. */
  private static final List<String> SEEN = new CopyOnWriteArrayList<>();

  private Http http;

  abstract URI start(Path weave) throws Exception;

  abstract void stop();

  /** The headers of a request by this person. */
  abstract String[] as(String person);

  static Aspect witness() {
    return registry -> registry.hook("witness", Object.class, Object.class,
        call -> SEEN.add(call.operation() + " by " + (call.person() == null ? "nobody" : call.person().name())));
  }

  @BeforeAll
  void startApplication(@TempDir Path directory) throws Exception {
    Files.copy(EXPENSES.resolve("openapi.yaml"), directory.resolve("openapi.yaml"));
    String hooks = "    hooks: { usecase.beforeApprove: witness, driven.beforeRead: witness, driven.beforeUpdate: witness }\n";
    http = new Http(start(Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(EXPENSES.resolve("weave.yaml")).replace("  /policies", hooks + "  /policies"))));
  }

  @AfterAll
  void stopApplication() {
    stop();
  }

  private Http.Answer send(String person, String method, String path, String body) throws Exception {
    return http.send(method, path, body, person.equals("nobody") ? new String[0] : as(person));
  }

  private String expense(boolean approved) throws Exception {
    String path = "/expenses/" + send("Sam", "POST", "/expenses", EXPENSE).body().path("id").asText();
    if (approved) assertEquals(200, send("Lea", "POST", path + "/approve", "").status());
    return path;
  }

  private JsonNode everything() throws Exception {
    return Http.normalize(JsonNodeFactory.instance.arrayNode().add(send("Lea", "GET", "/expenses", "").body())
        .add(send("Lea", "GET", "/policies", "").body()));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', useHeadersInDisplayName = true, textBlock = """
      operation            | nobody | Guest | Sam | Lea | Fay | Kim
      GET /expenses        | 401    | 403   | 200 | 200 | 200 | 200
      POST /expenses       | 401    | 403   | 201 | 403 | 403 | 403
      GET expense          | 401    | 200   | 200 | 200 | 200 | 200
      PUT expense          | 401    | 403   | 200 | 403 | 403 | 403
      DELETE expense       | 401    | 403   | 204 | 204 | 403 | 204
      POST expense/approve | 401    | 403   | 403 | 200 | 403 | 200
      POST expense/pay     | 401    | 403   | 403 | 403 | 403 | 200
      GET /policies        | 200    | 200   | 200 | 200 | 200 | 200
      GET policy           | 200    | 200   | 200 | 200 | 200 | 200
      POST /policies       | 401    | 403   | 403 | 201 | 403 | 201
      """)
  void everybodyMayDoWhatTheContractSays(String operation, int nobody, int guest, int sam, int lea, int fay, int kim)
      throws Exception {
    Map<String, Integer> expected = Map.of("nobody", nobody, "Guest", guest, "Sam", sam, "Lea", lea, "Fay", fay, "Kim", kim);
    String method = operation.split(" ")[0];
    for (var person : expected.entrySet()) {
      String path = operation.split(" ")[1];
      if (path.startsWith("expense")) path = path.replace("expense", expense(path.endsWith("pay")));
      if (path.equals("policy")) {
        path = "/policies/" + send("Lea", "POST", "/policies", "{\"title\":\"Rail first\"}").body().path("id").asText();
      }
      JsonNode before = everything();
      String body = method.equals("GET") || method.equals("DELETE") || path.matches(".*/(approve|pay)") ? "" : EXPENSE;
      if (path.equals("/policies") && !body.isEmpty()) body = "{\"title\":\"Rail first\"}";
      var answer = send(person.getKey(), method, path, body);
      assertEquals(person.getValue(), answer.status(), operation + " by " + person.getKey());
      if (answer.status() > 400) assertEquals(before, everything(), "a refused request has changed something");
      if (answer.status() == 401) assertTrue(answer.headers().firstValue("WWW-Authenticate").isPresent());
    }
  }

  @Test
  void whoMayNotDoItHearsNothingElse() throws Exception {
    String path = expense(false);
    assertEquals(403, send("Lea", "PUT", path, "{").status());
    assertEquals(400, send("Sam", "PUT", path, "{").status());
    assertEquals(401, send("nobody", "PUT", "/expenses/unknown", EXPENSE).status());
    assertEquals(403, send("Lea", "PUT", "/expenses/unknown", EXPENSE).status());
    assertEquals(404, send("Sam", "PUT", "/expenses/unknown", EXPENSE).status());
  }

  @Test
  void everyHookKnowsWhoActs() throws Exception {
    String path = expense(false);
    SEEN.clear();
    assertEquals(200, send("Lea", "POST", path + "/approve", "").status());
    assertEquals(3, SEEN.size(), SEEN::toString);
    assertTrue(SEEN.stream().allMatch(line -> line.endsWith(" by Lea")), SEEN::toString);
  }

  @Test
  void answersForAPersonStayOutOfCaches() throws Exception {
    String path = expense(false);
    assertEquals("no-store", send("Sam", "GET", path, "").headers().firstValue("Cache-Control").orElseThrow());
    assertTrue(send("Sam", "GET", "/policies", "").headers().firstValue("Cache-Control").isEmpty());
  }

  @Test
  void aBodyHasALimit() throws Exception {
    String large = "{\"title\":\"" + "x".repeat(1 << 20) + "\",\"amount\":1}";
    assertEquals(413, send("Sam", "POST", "/expenses", large).status());
    assertEquals(403, send("Lea", "POST", "/expenses", large).status());
  }

  /** The page offers only this. No role is named, neither the own ones nor those of others. */
  @Test
  void thePageHearsWhoAsksAndWhatThisPersonMayDo() throws Exception {
    var lea = send("Lea", "GET", "/ui/person.json", "");
    assertEquals("no-store", lea.headers().firstValue("Cache-Control").orElseThrow());
    assertEquals("Lea", lea.body().path("name").asText());
    assertEquals("{\"operations\":[\"list\",\"read\",\"delete\"],\"actions\":[\"approve\"]}",
        lea.body().path("may").path("/expenses").toString());
    var nobody = send("nobody", "GET", "/ui/person.json", "").body();
    assertTrue(nobody.path("name").isNull());
    assertEquals("{\"operations\":[],\"actions\":[]}", nobody.path("may").path("/expenses").toString());
    assertEquals("[\"list\",\"read\"]", nobody.path("may").path("/policies").path("operations").toString());
    for (String file : List.of("person.json", "app.json", "ui.js")) {
      String text = http.text("/ui/" + file, as("Lea"));
      assertTrue(List.of("STAFF", "LEAD", "FINANCE").stream().noneMatch(text::contains), file);
    }
  }
}
