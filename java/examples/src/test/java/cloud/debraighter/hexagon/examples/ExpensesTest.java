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

  private Server server;

  private static Weaver.Application application(Path weave, SignIn signIn) throws Exception {
    return Weaver.application(weave,
        Start.registry(UUID.randomUUID().toString(), new InMemoryBroker()).with(witness()).signIn(signIn));
  }

  @Override
  URI start(Path weave) throws Exception {
    server = new Server(0, application(weave, new InventedPersons(PERSONS)));
    return server.uri();
  }

  @Override
  void stop() {
    server.close();
  }

  @Override
  String[] as(String person) {
    return new String[] {"Cookie", "other=1; invented-person=" + person, "Sec-Fetch-Site", "same-origin"};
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
    var woven = application(EXPENSES.resolve("weave.yaml"), new InventedPersons(PERSONS)).resources();
    assertEquals(401, new RestEndpoint(woven).handle(request("GET", "/expenses", "cookie", "invented-person=Sam")).status());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "openapi: 3.1.0 | openapi: 3.0.3 | OpenAPI 3.0 allows no roles here",
      "    signIn: { type: http | signOn: { type: http | declares no security scheme 'signIn'",
      "type: http, scheme: bearer | type: apiKey, in: cookie, name: session | must be of type http",
      "{ signIn: [FINANCE, LEAD] } | { signIn: [FINANCE], other: [LEAD] } | two sign-ins at once are not supported",
      "[ { signIn: [STAFF] }, { signIn: [LEAD] } ] | [ { signIn: [] }, { signIn: [LEAD] } ] | [LEAD] has no effect",
      "[ { signIn: [STAFF] }, { signIn: [LEAD] } ] | [ { signIn: [LEAD, STAFF] }, { signIn: [LEAD] } ] | [LEAD] is enough",
      "/expenses/{id}/approve: | /expenses/{id}/approve:~    security: [ { signIn: [LEAD] } ] | /approve: security has no effect here",
      "components: | components:~  security: [ { signIn: [] } ] | components: security has no effect here"})
  void aMistakeInTheContractIsReported(String correct, String wrong, String message, @TempDir Path directory) throws Exception {
    String contract = Files.readString(EXPENSES.resolve("openapi.yaml"));
    assertTrue(contract.contains(correct));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(correct, wrong.replace("~", "\n")));
    Path weave = Files.copy(EXPENSES.resolve("weave.yaml"), directory.resolve("weave.yaml"));
    var error = assertThrows(IllegalArgumentException.class,
        () -> Weaver.check(weave, Start.registry("check", new InMemoryBroker())));
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  @Test
  void aResourceCannotTakeThePathOfTheSignIn(@TempDir Path directory) throws Exception {
    for (String name : new String[] {"openapi.yaml", "weave.yaml"}) {
      Files.writeString(directory.resolve(name), Files.readString(EXPENSES.resolve(name)).replace("/policies", "/sign-in"));
    }
    var error = assertThrows(IllegalArgumentException.class,
        () -> application(directory.resolve("weave.yaml"), new InventedPersons(PERSONS)));
    assertTrue(error.getMessage().contains("/sign-in: the path belongs to the sign-in"), error::getMessage);
  }

  private static RestEndpoint.Request request(String method, String path, String... headers) {
    Map<String, String> named = new HashMap<>(Map.of("host", "localhost:8080"));
    for (int i = 0; i < headers.length; i += 2) named.put(headers[i], headers[i + 1]);
    String[] parts = path.split("\\?", 2);
    return new RestEndpoint.Request(method, parts[0], parts.length == 2 ? parts[1] : null, named, new byte[0]);
  }

  private static RestEndpoint endpoint() throws Exception {
    return new RestEndpoint(application(EXPENSES.resolve("weave.yaml"), new InventedPersons(PERSONS)));
  }

  @Test
  void aPersonIsChosenAndLeavesAgain() throws Exception {
    var endpoint = endpoint();
    String page = new String(endpoint.handle(request("GET", "/sign-in")).body(), StandardCharsets.UTF_8);
    assertTrue(page.contains("These persons are invented") && page.contains("<button>Kim</button>"), page);
    var in = endpoint.handle(request("POST", "/sign-in?person=Sam&back=/ui/", "sec-fetch-site", "same-origin"));
    assertEquals(303, in.status());
    assertEquals("/ui/", in.headers().get("Location"));
    String cookie = in.headers().get("Set-Cookie");
    assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Lax"), cookie);
    assertEquals(200, endpoint.handle(request("GET", "/expenses", "cookie", cookie.split(";")[0])).status());
    var out = endpoint.handle(request("POST", "/sign-out", "sec-fetch-site", "same-origin"));
    assertTrue(out.headers().get("Set-Cookie").contains("Max-Age=0"));
    assertEquals(405, endpoint.handle(request("GET", "/sign-out")).status());
    assertEquals(400, endpoint.handle(request("POST", "/sign-in?person=Eve", "sec-fetch-site", "same-origin")).status());
    assertEquals(401, endpoint.handle(request("GET", "/expenses", "cookie", "invented-person=Eve")).status());
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example/", "//evil.example/", "/\\evil.example", "javascript:alert(1)", "/a%0D%0Ab", ""})
  void theWayBackStaysInTheApplication(String back) throws Exception {
    var answer = endpoint().handle(request("POST", "/sign-in?person=Sam&back=" + back, "sec-fetch-site", "same-origin"));
    assertEquals("/ui/", answer.headers().get("Location"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"forwarded", "x-forwarded-for", "x-forwarded-host", "via", "x-real-ip"})
  void behindAProxyNobodyIsInvented(String header) throws Exception {
    var endpoint = endpoint();
    assertEquals(403, endpoint.handle(request("GET", "/expenses", header, "x", "cookie", "invented-person=Sam")).status());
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
        "content-type", "application/json", "cookie", "invented-person=Sam", "sec-fetch-site", "same-origin"),
        "{\"title\":\"Train\",\"amount\":1}".getBytes(StandardCharsets.UTF_8)));
    String id = new ObjectMapper().readTree(created.body()).path("id").asText();
    assertEquals(status, endpoint.handle(
        request("DELETE", "/expenses/" + id, "cookie", "invented-person=Sam", header, value)).status());
  }

  @Test
  void aNameIsShownAsText() throws Exception {
    Map<String, Set<String>> persons = new LinkedHashMap<>(Map.of("<b>\"Zoë\" & Co", Set.of()));
    var invented = new InventedPersons(persons);
    var asked = new SignIn.Request("GET", "/sign-in", null, Map.of());
    assertTrue(invented.answer(asked).html().contains("<button>&lt;b>&quot;Zoë&quot; &amp; Co</button>"));
    assertNull(invented.person(asked));
    var in = invented.answer(new SignIn.Request("POST", "/sign-in",
        "person=" + URLEncoder.encode("<b>\"Zoë\" & Co", StandardCharsets.UTF_8), Map.of()));
    String cookie = in.headers().get("Set-Cookie").split(";")[0];
    assertEquals("<b>\"Zoë\" & Co", invented.person(new SignIn.Request("GET", "/", null, Map.of("cookie", cookie))).name());
    assertThrows(Problem.class, () -> invented.person(new SignIn.Request("GET", "/", null, Map.of("cookie", "invented-person=%zz"))));
  }
}
