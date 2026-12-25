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
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExpensesTest extends InventedPersonsSuite {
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

  private static String cookieOf(String person) {
    return COOKIE + "." + person;
  }

  @Override
  String startAddress() {
    return INVENTED.start();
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
    assertEquals(401, new RestEndpoint(woven).handle(request("GET", "/expenses", "cookie", cookieOf("Sam"))).status());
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
    assertEquals(403, endpoint.handle(request("POST", approve, "cookie", cookieOf("Sam"), "sec-fetch-site", "same-origin")).status());
    assertEquals(404, endpoint.handle(request("POST", approve, "cookie", cookieOf("Lea"), "sec-fetch-site", "same-origin")).status());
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
