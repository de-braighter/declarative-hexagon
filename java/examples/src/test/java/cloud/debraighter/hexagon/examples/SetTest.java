package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Catalogue;
import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.ui.UiPages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An open place asks for a contract, and the weave file chooses with set who keeps it. */
class SetTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final String LENDING = "parts:\n  lending: { use: " + EXAMPLES.resolve("lending/weave.yaml") + " }\n";

  @TempDir Path directory;
  private final InMemoryBroker broker = new InMemoryBroker();
  private final Catalogue catalogue = Start.catalogue(UUID.randomUUID().toString(), broker);

  /** Only what is the application's own: the use cases, and the rule the library brings. */
  private static Registry code(String part) {
    return part.endsWith("library") ? Library.code(Start.useCases()) : part.isEmpty() ? null : Start.useCases();
  }

  private Path weave(String content) throws IOException {
    return Files.writeString(directory.resolve("weave.yaml"), content);
  }

  private String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, catalogue, SetTest::code)).getMessage();
  }

  @Test
  void aPlaceWhereItRunsFillsWhatTheApplicationLeavesOpen() throws Exception {
    Path local = EXAMPLES.resolve("lending-local/weave.yaml");
    assertEquals(Set.of(), Weaver.describe(local).open());

    try (Server server = new Server(0, Weaver.application(local, catalogue, SetTest::code))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      assertEquals(422, http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":61}").status());
      http.send("POST", "/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/desk/pickups/" + id, "").body().path("status").asText());
    }
  }

  /** The persons and the page belong to the whole, whoever fills the places of the part. */
  @Test
  void thePartThatSetFillsHasTheSignInOfTheWhole() throws Exception {
    Path weave = weave("parts:\n  expenses: { use: " + EXAMPLES.resolve("expenses/weave.yaml") + " }\n"
        + "set: { http: rest, expenses.store: database in memory }\n");
    var invented = new InventedPersons(Map.of("Sam", Set.of("STAFF")));
    try (Server server = new Server(0, Weaver.application(weave, catalogue,
        part -> part.isEmpty() ? new Registry().with(UiPages.aspect()).signIn(invented) : Start.useCases()))) {
      Http http = new Http(server.uri());
      assertEquals(401, http.send("GET", "/expenses", "").status());
      var in = http.page("POST", invented.start() + "&person=Sam", "Sec-Fetch-Site", "same-origin");
      String cookie = in.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
      assertEquals(200, http.send("GET", "/expenses", "", "Cookie", cookie, "Sec-Fetch-Site", "same-origin").status());
      assertEquals("Expenses", http.send("GET", "/ui/app.json", "").body().path("title").asText());
    }
  }

  @Test
  void whatIsSetIsOpenNoMore() throws IOException {
    Path weave = weave(LENDING + "set: { broker: broker in the process, lending.desk.store: database in memory }\n");
    assertEquals(Set.of("http", "lending.library.store"), Weaver.describe(weave).open());

    Files.writeString(Files.createDirectory(directory.resolve("inner")).resolve("weave.yaml"),
        LENDING + "set: { lending.desk.store: database in memory }\n");
    String problem = problem(weave("parts:\n  site: { use: inner/weave.yaml }\nset: { site.lending.desk.store: database in memory }\n"));
    assertTrue(problem.contains("set: there is no open place 'site.lending.desk.store', open are [broker, http, site.lending.library.store]"), problem);
  }

  @Test
  void whatIsNotSetIsNamedAtTheStart() throws IOException {
    String problem = problem(weave(LENDING + "set: { http: rest, broker: broker in the process, lending.library.store: database in memory }\n"));
    assertTrue(problem.contains("Still open: lending.desk.store."), problem);
  }

  @Test
  void theCodeMayStillFillAPlace() throws IOException {
    Path weave = weave(LENDING + "set: { http: rest, broker: broker in the process, lending.library.store: database in memory }\n");
    var plain = Start.registries(UUID.randomUUID().toString(), broker);
    Function<String, Registry> registries = part -> part.equals("lending.desk") ? plain.apply(part) : code(part);
    Weaver.check(weave, catalogue, registries);
  }

  @Test
  void anOfferHasToKeepTheContractOfThePlace() throws IOException {
    String problem = problem(weave(LENDING + "set: { broker: database in memory, http: rset, lending.desk.store: database in memory }\n"));
    assertTrue(problem.contains("set: broker takes a broker, and 'database in memory' is a store"), problem);
    assertTrue(problem.contains("set: the catalogue has no 'rset' for http, known are [broker in the process, database in memory, rest]"), problem);
  }

  @Test
  void aPlaceThatDoesNotExistIsAMistake() throws IOException {
    String problem = problem(weave(LENDING + "set: { http: rest, broker: broker in the process, lending.desks.store: database in memory }\n"));
    assertTrue(problem.contains("set: there is no open place 'lending.desks.store'"), problem);
  }

  @Test
  void setNeedsACatalogue() throws IOException {
    Path local = EXAMPLES.resolve("lending-local/weave.yaml");
    String problem = assertThrows(IllegalArgumentException.class, () -> Weaver.check(local, SetTest::code)).getMessage();
    assertTrue(problem.contains("set needs a catalogue to choose from"), problem);
    assertThrows(IllegalArgumentException.class, () -> new Catalogue().offer("cache", "cache", part -> registry -> {}));
  }

  @Test
  void aPartMayFillItsOwnPlaces() throws IOException {
    Path source = EXAMPLES.resolve("desk");
    String desk = Files.readString(source.resolve("weave.yaml"))
        .replace("openapi.yaml", source.resolve("openapi.yaml").toString()).replace("asyncapi.yaml", source.resolve("asyncapi.yaml").toString())
        .replace("../pickup-point/weave.yaml", EXAMPLES.resolve("pickup-point/weave.yaml").toString());
    Path weave = weave(desk + "\nset: { store: database in memory }\n");
    assertEquals(Set.of("broker", "http"), Weaver.describe(weave).open());
    Weaver.check(weave, catalogue, part -> Start.useCases().with(cloud.debraighter.hexagon.rest.RestDelegate.aspect())
        .with(cloud.debraighter.hexagon.messages.MessageDelegate.aspect(broker)));
  }

  /** The part a-b, and the part b of the part a. */
  @Test
  void twoPlacesNeverShareAStore() throws Exception {
    Path tasks = EXAMPLES.resolve("tasks/weave.yaml");
    Files.writeString(directory.resolve("a.yaml"), "parts:\n  b: { use: " + tasks + ", at: /b }\n");
    Path weave = weave("parts:\n  a: { use: a.yaml, at: /a }\n  a-b: { use: " + tasks + ", at: /ab }\n"
        + "set: { http: rest, a.b.store: database in memory, a-b.store: database in memory }\n");
    try (Server server = new Server(0, Weaver.application(weave, catalogue, SetTest::code))) {
      Http http = new Http(server.uri());
      assertEquals(201, http.send("POST", "/a/b/tasks", "{\"title\":\"Plants\"}").status());
      assertEquals(0, http.send("GET", "/ab/tasks", "").body().size());
    }
  }

  private static final String EXPENSES = "{ use: " + EXAMPLES.resolve("expenses/weave.yaml") + " }\n";
  private static final InventedPersons SAM = new InventedPersons(Map.of("Sam", Set.of("STAFF")));

  @Test
  void aSignInIsAnOpenPlaceOfTheWhole() throws Exception {
    Path weave = weave("parts:\n  expenses: " + EXPENSES);
    assertEquals(Set.of("http", "signIn", "expenses.store"), Weaver.describe(weave).open());
    assertEquals(Set.of("signIn"), Weaver.open(weave, part -> Start.registry(UUID.randomUUID().toString(), broker)));
    assertEquals(Set.of(), Weaver.open(weave, part -> Start.registry(UUID.randomUUID().toString(), broker).signIn(SAM)));
  }

  /** The whole application brings no code of its own here, and still has the sign-in, also where a part chooses it. */
  @Test
  void theCatalogueGivesTheWholeItsSignIn() throws Exception {
    catalogue.offer("sam", Description.SIGN_IN, part -> registry -> registry.signIn(SAM));
    Files.writeString(directory.resolve("inner.yaml"), "parts:\n  expenses: " + EXPENSES + "set: { signIn: sam }\n");
    for (String content : new String[] {
        "parts:\n  expenses: " + EXPENSES + "set: { signIn: sam, http: rest, expenses.store: database in memory }\n",
        "parts:\n  inner: { use: inner.yaml }\nset: { http: rest, inner.expenses.store: database in memory }\n"}) {
      try (Server server = new Server(0, Weaver.application(weave(content), catalogue, SetTest::code))) {
        Http http = new Http(server.uri());
        assertEquals(401, http.send("GET", "/expenses", "").status());
        assertEquals(200, http.send("GET", "/expenses", "", "Authorization", SAM.bearer("Sam")).status());
      }
    }
  }

  @Test
  void theFilesOfAnApplicationChooseOneSignIn() throws IOException {
    catalogue.offer("sam", Description.SIGN_IN, part -> registry -> registry.signIn(SAM));
    catalogue.offer("tom", Description.SIGN_IN, part -> registry -> registry.signIn(SAM));
    Files.writeString(directory.resolve("one.yaml"), "parts:\n  expenses: " + EXPENSES + "set: { signIn: sam }\n");
    Files.writeString(directory.resolve("two.yaml"), "parts:\n  expenses: " + EXPENSES + "set: { signIn: tom }\n");
    String problem = problem(weave("parts:\n  one: { use: one.yaml, at: /one }\n  two: { use: two.yaml, at: /two }\n"));
    assertTrue(problem.contains("set: the whole application has one signIn, and its files choose several: [sam, tom]"), problem);
    String wrong = problem(weave("parts:\n  expenses: " + EXPENSES + "set: { signIn: rest }\n"));
    assertTrue(wrong.contains("set: signIn takes a signIn, and 'rest' is a http"), wrong);
  }

  /** The files say who may know the persons, so an application of a company never starts with invented ones. */
  @Test
  void aStartOffersTheSignInItHas() throws Exception {
    Path invented = weave("parts:\n  expenses: " + EXPENSES + "set: { signIn: invented persons }\n");
    Start.start(invented, 0, UUID.randomUUID().toString(), broker, SAM).close();
    Weaver.check(invented, Start.offers(), Start.registries("check", broker));
    Path provider = weave("parts:\n  expenses: " + EXPENSES + "set: { signIn: provider of OpenID Connect }\n");
    Weaver.check(provider, Start.offers(), Start.registries("check", broker));
    String problem = assertThrows(IllegalArgumentException.class,
        () -> Start.start(provider, 0, UUID.randomUUID().toString(), broker, SAM)).getMessage();
    assertTrue(problem.contains("set: the catalogue has no 'provider of OpenID Connect' for signIn, known are "
        + "[broker in the process, database in memory, invented persons, rest]"), problem);
  }
}
