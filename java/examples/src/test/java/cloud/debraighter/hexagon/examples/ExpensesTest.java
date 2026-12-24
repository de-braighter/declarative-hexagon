package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExpensesTest extends ExpensesSuite {
  private static final Map<String, Set<String>> PERSONS = Map.of("Sam", Set.of("STAFF"), "Lea", Set.of("LEAD"),
      "Fay", Set.of("FINANCE"), "Kim", Set.of("FINANCE", "LEAD"), "Guest", Set.of());
  private static final InventedPersons INVENTED = new InventedPersons(PERSONS);
  private static final String KEY = INVENTED.start().split("key=")[1];
  /** With the key and without a person. */
  private static final String COOKIE = INVENTED.answer(new SignIn.Request("GET", "/sign-in", "key=" + KEY, Map.of()))
      .headers().get("Set-Cookie").split(";")[0];

  private Server server;

  /** The database of a test, in memory unless it says otherwise. */
  String database() {
    return UUID.randomUUID().toString();
  }

  private Weaver.Application application(Path weave, SignIn signIn) throws Exception {
    return Weaver.application(weave,
        Start.registry(database(), new InMemoryBroker()).with(witness()).signIn(signIn));
  }

  @Override
  URI start(Path weave) throws Exception {
    server = new Server(0, application(weave, INVENTED));
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }

  private static String cookie(String person) {
    return COOKIE + "." + person;
  }

  @Override
  String[] as(String person) {
    return new String[] {"Cookie", "other=1; " + cookie(person), "Sec-Fetch-Site", "same-origin"};
  }

  @Test
  void aContractThatAsksForAPersonDoesNotStartWithoutASignIn() {
    Path weave = EXPENSES.resolve("weave.yaml");
    var error = assertThrows(IllegalArgumentException.class, () -> application(weave, null));
    assertTrue(error.getMessage().contains("/policies: the contract asks for a person"), error::getMessage);
    // Whether there is one belongs to the place where the application runs, so the check of the files is fine.
    assertDoesNotThrow(() -> Weaver.check(weave, Start.registry("check", new InMemoryBroker())));
  }

  /** Somebody who puts the parts together by hand and forgets the sign-in shuts everybody out, not in. */
  @Test
  void withoutASignInNobodyIsLetIn() throws Exception {
    var woven = application(EXPENSES.resolve("weave.yaml"), INVENTED).resources();
    assertEquals(401, new RestEndpoint(woven).handle(request("GET", "/expenses", "cookie", cookie("Sam"))).status());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "openapi: 3.1.0 | openapi: 3.0.3 | OpenAPI 3.0 allows no roles here",
      "    signIn: { type: http | signOn: { type: http | declares no security scheme 'signIn'",
      "type: http, scheme: bearer | type: apiKey, in: cookie, name: session | must be of type http",
      "{ signIn: [FINANCE, LEAD] } | { signIn: [FINANCE], other: [LEAD] } | two sign-ins at once are not supported",
      "[ { signIn: [STAFF] }, { signIn: [LEAD] } ] | [ { signIn: [] }, { signIn: [LEAD] } ] | [LEAD] has no effect",
      "[ { signIn: [STAFF] }, { signIn: [LEAD] } ] | [ { signIn: [LEAD, STAFF] }, { signIn: [LEAD] } ] | [LEAD] is enough",
      "/expenses/{id}/approve: | /expenses/{id}/approve:~    security: [ { signIn: [LEAD] } ] | paths /expenses/{id}/approve security: has no effect",
      "security: [ { signIn: [STAFF] } ] | security: [ { signIn: STAFF } ] | must be a list of entries",
      "security: [ { signIn: [STAFF] } ] | security: [ signIn ] | must be a list of entries",
      "security: [ { signIn: [STAFF] } ] | security: STAFF | must be a list of entries",
      "security: [ { signIn: [STAFF] } ] | security: | must be a list of entries",
      "security: [ { signIn: [STAFF] } ] | security: { signIn: [STAFF] } | must be a list of entries",
      "security: [ { signIn: [] } ] | security: [ signIn ] | must be a list of entries",
      "security: [ { signIn: [] } ] | security: | must be a list of entries",
      "security: [ { signIn: [LEAD] } ] | Security: [ { signIn: [LEAD] } ] | approve post Security: has no effect",
      "info: { title: Expenses, version: 1.0.0 } | info: { title: Expenses, version: 1.0.0, security: [] } | info security: has no effect",
      "/policies: | /expenses/{key}/approve:~    post: { security: [], responses: { '200': { $ref: '#/components/responses/Expense' } } }~  /policies: | is the same operation",
      "openapi: 3.1.0 | openapi: 3.2.0 | only the versions 3.0 and 3.1",
      "signIn: { type: http, scheme: | signIn: { type: http, schema: | components securitySchemes signIn",
      "security: [ { signIn: [LEAD] } ]~      responses: { | responses: { security: [ { signIn: [LEAD] } ], | responses security: has no effect",
      "/policies: | /other/{id}: { $ref: '#/components/pathItems/Other' }~  /policies: | /other/{id}: $ref is not supported here",
      "components: | components:~  security: [ { signIn: [] } ] | components security: has no effect"})
  void aMistakeInTheContractIsReported(String correct, String wrong, String message, @TempDir Path directory) throws Exception {
    String contract = Files.readString(EXPENSES.resolve("openapi.yaml"));
    correct = correct.replace("~", "\n");
    assertTrue(contract.contains(correct));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(correct, wrong.replace("~", "\n")));
    Path weave = Files.copy(EXPENSES.resolve("weave.yaml"), directory.resolve("weave.yaml"));
    var error = assertThrows(IllegalArgumentException.class,
        () -> Weaver.check(weave, Start.registry("check", new InMemoryBroker())));
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  /** The anchor has the name of another role on purpose. */
  @Test
  void anAliasIsWhatItStandsFor(@TempDir Path directory) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), Files.readString(EXPENSES.resolve("openapi.yaml"))
        .replaceFirst("\\[LEAD]", "[&STAFF LEAD]").replaceFirst("(approve:[\\s\\S]*?)\\[LEAD]", "$1[*STAFF]"));
    Path weave = Files.copy(EXPENSES.resolve("weave.yaml"), directory.resolve("weave.yaml"));
    var endpoint = new RestEndpoint(application(weave, INVENTED));
    String approve = "/expenses/missing/approve";
    assertEquals(403, endpoint.handle(request("POST", approve, "cookie", cookie("Sam"), "sec-fetch-site", "same-origin")).status());
    assertEquals(404, endpoint.handle(request("POST", approve, "cookie", cookie("Lea"), "sec-fetch-site", "same-origin")).status());
  }

  @Test
  void aResourceCannotTakeThePathOfTheSignIn(@TempDir Path directory) throws Exception {
    for (String name : new String[] {"openapi.yaml", "weave.yaml"}) {
      Files.writeString(directory.resolve(name), Files.readString(EXPENSES.resolve(name)).replace("/policies", "/sign-in"));
    }
    var error = assertThrows(IllegalArgumentException.class,
        () -> application(directory.resolve("weave.yaml"), INVENTED));
    assertTrue(error.getMessage().contains("/sign-in: the path belongs to the sign-in"), error::getMessage);
  }

  private static RestEndpoint.Request request(String method, String path, String... headers) {
    Map<String, String> named = new HashMap<>(Map.of("host", "localhost:8080"));
    for (int i = 0; i < headers.length; i += 2) named.put(headers[i], headers[i + 1]);
    String[] parts = path.split("\\?", 2);
    return new RestEndpoint.Request(method, parts[0], parts.length == 2 ? parts[1] : null, named, new byte[0]);
  }

  private RestEndpoint endpoint() throws Exception {
    return new RestEndpoint(application(EXPENSES.resolve("weave.yaml"), INVENTED));
  }

  @Test
  void aPersonIsChosenAndLeavesAgain() throws Exception {
    var endpoint = endpoint();
    // The key goes from the address into the cookie, so that it does not stay in the history.
    var first = endpoint.handle(request("GET", INVENTED.start()));
    assertEquals(303, first.status());
    assertEquals("/sign-in?back=%2Fui%2F", first.headers().get("Location"));
    String page = new String(endpoint.handle(request("GET", "/sign-in", "cookie", first.headers().get("Set-Cookie").split(";")[0])).body(), StandardCharsets.UTF_8);
    assertTrue(page.contains("These persons are invented") && page.contains("<button>Kim</button>"), page);
    var in = endpoint.handle(request("POST", "/sign-in?key=" + KEY + "&person=Sam&back=/ui/", "sec-fetch-site", "same-origin"));
    assertEquals(303, in.status());
    assertEquals("/ui/", in.headers().get("Location"));
    String cookie = in.headers().get("Set-Cookie");
    assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Lax"), cookie);
    assertEquals(200, endpoint.handle(request("GET", "/expenses", "cookie", cookie.split(";")[0])).status());
    var out = endpoint.handle(request("POST", "/sign-out", "sec-fetch-site", "same-origin", "cookie", cookie("Sam")));
    assertEquals(204, out.status());
    String nobody = out.headers().get("Set-Cookie").split(";")[0];
    assertEquals(401, endpoint.handle(request("GET", "/expenses", "cookie", nobody)).status());
    // The key is still there, so the next person can be chosen.
    assertEquals(200, endpoint.handle(request("GET", "/sign-in", "cookie", nobody)).status());
    assertEquals(405, endpoint.handle(request("GET", "/sign-out")).status());
    assertEquals(400, endpoint.handle(request("POST", "/sign-in?key=" + KEY + "&person=Eve", "sec-fetch-site", "same-origin")).status());
    assertEquals(401, endpoint.handle(request("GET", "/expenses", "cookie", cookie("Eve"))).status());
  }

  /** A proxy need not show itself, so the header alone would not be enough. */
  @Test
  void withoutTheKeyNobodyIsInvented() throws Exception {
    var endpoint = endpoint();
    assertEquals(403, endpoint.handle(request("GET", "/sign-in")).status());
    assertEquals(403, endpoint.handle(request("GET", "/sign-in?key=guess")).status());
    assertEquals(403, endpoint.handle(request("POST", "/sign-in?person=Sam", "sec-fetch-site", "same-origin")).status());
    String name = COOKIE.split("=")[0];
    for (String cookie : new String[] {name + "=Sam", name + "=.Sam", name + "=guess.Sam", name + "=" + KEY}) {
      assertEquals(401, endpoint.handle(request("GET", "/expenses", "cookie", cookie)).status(), cookie);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example/", "//evil.example/", "/\\evil.example", "javascript:alert(1)", "/a%0D%0Ab", "/%C4%8D%C4%8ASet-Cookie:x=y",
      "/%C4%AFevil.example", ""})
  void theWayBackStaysInTheApplication(String back) throws Exception {
    var answer = endpoint().handle(request("POST", "/sign-in?key=" + KEY + "&person=Sam&back=" + back, "sec-fetch-site", "same-origin"));
    assertEquals("/ui/", answer.headers().get("Location"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"forwarded", "x-forwarded-for", "x-forwarded-host", "via", "x-real-ip"})
  void behindAProxyNobodyIsInvented(String header) throws Exception {
    var endpoint = endpoint();
    assertEquals(403, endpoint.handle(request("GET", "/expenses", header, "x", "cookie", cookie("Sam"))).status());
    assertEquals(403, endpoint.handle(request("GET", "/sign-in", header, "x")).status());
  }

  /** A cookie is sent by the browser whoever has made the page, so a change with it has to show where it comes from. */
  @ParameterizedTest
  @CsvSource(nullValues = "none", value = {
      "sec-fetch-site, same-origin,           204", "origin, http://localhost:8080,   204",
      "x-other,        x,                     403", "origin, http://evil.example,     403",
      "sec-fetch-site, cross-site,            403", "sec-fetch-site, same-site,       403"})
  void aChangeWithACookieShowsWhereItComesFrom(String header, String value, int status) throws Exception {
    var endpoint = endpoint();
    var created = endpoint.handle(new RestEndpoint.Request("POST", "/expenses", null, Map.of("host", "localhost:8080",
        "content-type", "application/json", "cookie", cookie("Sam"), "sec-fetch-site", "same-origin"),
        "{\"title\":\"Train\",\"amount\":1}".getBytes(StandardCharsets.UTF_8)));
    String id = new ObjectMapper().readTree(created.body()).path("id").asText();
    assertEquals(status, endpoint.handle(
        request("DELETE", "/expenses/" + id, "cookie", cookie("Sam"), header, value)).status());
  }

  @Test
  void aNameIsShownAsText() throws Exception {
    Map<String, Set<String>> persons = new LinkedHashMap<>(Map.of("<b>\"Zoë\" & Co", Set.of()));
    var invented = new InventedPersons(persons);
    String key = invented.answer(new SignIn.Request("GET", "/sign-in", invented.start().split("\\?")[1], Map.of()))
        .headers().get("Set-Cookie").split(";")[0];
    var asked = new SignIn.Request("GET", "/sign-in", null, Map.of("cookie", key));
    assertTrue(invented.answer(asked).html().contains("<button>&lt;b>&quot;Zoë&quot; &amp; Co</button>"));
    assertNull(invented.person(asked));
    var in = invented.answer(new SignIn.Request("POST", "/sign-in", invented.start().split("\\?")[1] + "&person=" + URLEncoder.encode("<b>\"Zoë\" & Co", StandardCharsets.UTF_8), Map.of()));
    String cookie = in.headers().get("Set-Cookie").split(";")[0];
    assertEquals("<b>\"Zoë\" & Co", invented.person(new SignIn.Request("GET", "/", null, Map.of("cookie", cookie))).name());
    assertThrows(Problem.class, () -> invented.person(new SignIn.Request("GET", "/", null, Map.of("cookie", key.split("=")[0] + "=%zz"))));
  }
}
