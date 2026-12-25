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
import org.junit.jupiter.params.provider.ValueSource;

/** The contract says who may do what, and every person gets exactly that. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class ExpensesSuite {
  static final Path EXPENSES = Path.of("../../example/expenses");
  private static final String EXPENSE = "{\"title\":\"Train\",\"amount\":12.5}";

  /** Who acted, as the hooks have seen it. */
  static final List<String> SEEN = new CopyOnWriteArrayList<>();

  Http http;
  private URI address;

  /** Starts the build with the persons of example/expenses/persons.yaml, and the hook witness. */
  abstract URI start(Path weave) throws Exception;

  /** Where invented persons begin, with the key that the start has printed, such as /sign-in?key=… */
  abstract String startAddress();

  abstract void stop();

  static Aspect witness() {
    return registry -> registry.hook("witness", Object.class, Object.class,
        call -> SEEN.add(call.operation() + " by " + (call.person() == null ? "nobody" : call.person().name())));
  }

  @BeforeAll
  void startApplication(@TempDir Path directory) throws Exception {
    Files.copy(EXPENSES.resolve("openapi.yaml"), directory.resolve("openapi.yaml"));
    String hooks = "    hooks: { usecase.beforeApprove: witness, driven.beforeRead: witness, driven.beforeUpdate: witness }\n";
    address = start(Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(EXPENSES.resolve("weave.yaml")).replace("  /policies", hooks + "  /policies")));
    http = new Http(address);
    learnTheKey(address, startAddress());
  }

  @AfterAll
  void stopApplication() {
    stop();
  }

  Http.Answer send(String person, String method, String path, String body) throws Exception {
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

  /** Where invented persons begin: the sign-in with the key that the start has printed. */
  private String key;
  /** The cookie with the key and without a person. */
  private String cookie;

  private void learnTheKey(URI address, String start) throws Exception {
    key = start.split("key=")[1];
    var first = new Http(address).page("GET", start);
    assertEquals(303, first.status());
    assertEquals("/sign-in?back=%2Fui%2F", first.headers().firstValue("Location").orElseThrow());
    cookie = first.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  }

  private String cookie(String person) {
    return cookie + "." + person;
  }

  /** The headers of a request by this person, with another cookie beside. */
  String[] as(String person) {
    return new String[] {"Cookie", "other=1; " + cookie(person), "Sec-Fetch-Site", "same-origin"};
  }

  @Test
  void aPersonIsChosenAndLeavesAgain() throws Exception {
    String page = http.page("GET", "/sign-in", "Cookie", cookie).text();
    assertTrue(page.contains("These persons are invented") && page.contains("<button>Kim</button>"), page);
    var in = http.page("POST", "/sign-in?key=" + key + "&person=Sam&back=/ui/", "Sec-Fetch-Site", "same-origin");
    assertEquals(303, in.status());
    assertEquals("/ui/", in.headers().firstValue("Location").orElseThrow());
    String chosen = in.headers().firstValue("Set-Cookie").orElseThrow();
    assertTrue(chosen.contains("HttpOnly") && chosen.contains("SameSite=Lax"), chosen);
    assertEquals(200, http.page("GET", "/expenses", "Cookie", chosen.split(";")[0]).status());
    var out = http.page("POST", "/sign-out", "Sec-Fetch-Site", "same-origin", "Cookie", cookie("Sam"));
    assertEquals(204, out.status());
    String nobody = out.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    assertEquals(401, http.page("GET", "/expenses", "Cookie", nobody).status());
    // The key is still there, so the next person can be chosen.
    assertEquals(200, http.page("GET", "/sign-in", "Cookie", nobody).status());
    assertEquals(405, http.page("GET", "/sign-out").status());
    assertEquals(400, http.page("POST", "/sign-in?key=" + key + "&person=Eve", "Sec-Fetch-Site", "same-origin").status());
    assertEquals(401, http.page("GET", "/expenses", "Cookie", cookie("Eve")).status());
  }

  /** A proxy need not show itself, so the header alone would not be enough. */
  @Test
  void withoutTheKeyNobodyIsInvented() throws Exception {
    assertEquals(403, http.page("GET", "/sign-in").status());
    assertEquals(403, http.page("GET", "/sign-in?key=guess").status());
    assertEquals(403, http.page("POST", "/sign-in?person=Sam", "Sec-Fetch-Site", "same-origin").status());
    String name = cookie.split("=")[0];
    for (String sent : new String[] {name + "=Sam", name + "=.Sam", name + "=guess.Sam", name + "=" + key}) {
      assertEquals(401, http.page("GET", "/expenses", "Cookie", sent).status(), sent);
    }
  }

  /** A backslash cannot stand in an address, so it is sent as the browser sends it. */
  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example/", "//evil.example/", "/%5Cevil.example", "javascript:alert(1)", "/a%0D%0Ab",
      "/%C4%8D%C4%8ASet-Cookie:x=y", "/%C4%AFevil.example", ""})
  void theWayBackStaysInTheApplication(String back) throws Exception {
    var answer = http.page("POST", "/sign-in?key=" + key + "&person=Sam&back=" + back, "Sec-Fetch-Site", "same-origin");
    assertEquals("/ui/", answer.headers().firstValue("Location").orElseThrow());
  }

  @ParameterizedTest
  @ValueSource(strings = {"Forwarded", "X-Forwarded-For", "X-Forwarded-Host", "Via", "X-Real-IP"})
  void behindAProxyNobodyIsInvented(String header) throws Exception {
    assertEquals(403, http.page("GET", "/expenses", header, "x", "Cookie", cookie("Sam")).status());
    assertEquals(403, http.page("GET", "/sign-in", header, "x").status());
  }

  /** A cookie is sent by the browser whoever has made the page, so a change with it has to show where it comes from. */
  @ParameterizedTest
  @CsvSource({"Sec-Fetch-Site, same-origin, 204", "Origin, this, 204", "X-Other, x, 403",
      "Origin, http://evil.example, 403", "Sec-Fetch-Site, cross-site, 403", "Sec-Fetch-Site, same-site, 403"})
  void aChangeWithACookieShowsWhereItComesFrom(String header, String value, int status) throws Exception {
    String path = expense(false);
    String origin = value.equals("this") ? address.getScheme() + "://" + address.getRawAuthority() : value;
    assertEquals(status, http.page("DELETE", path, "Cookie", cookie("Sam"), header, origin).status());
  }
}
