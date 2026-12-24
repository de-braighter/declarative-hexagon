package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Catalogue;
import cloud.debraighter.hexagon.Kit;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A catalogue file says what there is to choose. A blueprint has settings, and every entry around it fills
 * some of them: what an enterprise fixes, nobody further out can change.
 */
class CatalogueTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final Path LOCAL = EXAMPLES.resolve("lending-local");

  @TempDir Path directory;
  private final Map<String, String> secrets = Map.of("LENDING_DATABASE_PASSWORD", "not written down");

  private static Registry code(String part) {
    return part.endsWith("library") ? Library.code(Start.useCases()) : part.isEmpty() ? null : Start.useCases();
  }

  private Catalogue catalogue(Path file) throws IOException {
    return Start.catalogue(file, UUID.randomUUID().toString(), new InMemoryBroker()).secrets(secrets::get);
  }

  /** The catalogue of the example with more entries, and the lending application with the store named here. */
  private String problem(String entries, String store) throws IOException {
    Path file = Files.writeString(directory.resolve("catalogue.yaml"), Files.readString(LOCAL.resolve("catalogue.yaml")) + entries);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), """
        parts:
          lending: { use: %s }
        set:
          http: rest
          broker: broker in the process
          lending.library.store: %s
          lending.desk.store: database in memory
        """.formatted(EXAMPLES.resolve("lending/weave.yaml"), store));
    Catalogue catalogue = catalogue(file);
    return assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, catalogue, CatalogueTest::code)).getMessage();
  }

  @Test
  void theExampleRunsWithWhatItsCatalogueSays() throws Exception {
    try (Server server = new Server(0, Weaver.application(LOCAL.resolve("weave.yaml"), catalogue(LOCAL.resolve("catalogue.yaml")),
        CatalogueTest::code))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      http.send("POST", "/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/desk/pickups/" + id, "").body().path("status").asText());
    }
  }

  /** The part b of a and the part a-b are two parts. */
  @Test
  void everyPartHasAStoreOfItsOwn() throws Exception {
    for (String part : List.of("tasks", "around")) Files.createDirectories(directory.resolve(part));
    String tasks = Path.of("../../example/tasks/weave.yaml").toAbsolutePath().toString();
    Files.writeString(directory.resolve("around/weave.yaml"), "parts:\n  b: { use: " + tasks + ", at: /b }\n");
    Path weave = Files.writeString(directory.resolve("weave.yaml"), """
        parts:
          a: { use: around/weave.yaml, at: /a }
          a-b: { use: TASKS, at: /ab }
        set: { http: rest, a.b.store: database in memory, a-b.store: database in memory }
        """.replace("TASKS", tasks));
    try (Server server = new Server(0, Weaver.application(weave, catalogue(LOCAL.resolve("catalogue.yaml")), CatalogueTest::code))) {
      Http http = new Http(server.uri());
      assertEquals(201, http.send("POST", "/a/b/tasks", "{\"title\":\"First\"}").status());
      assertEquals(1, http.send("GET", "/a/b/tasks", "").body().size());
      assertEquals(0, http.send("GET", "/ab/tasks", "").body().size());
    }
  }

  @Test
  void whatIsFixedStaysFixed() throws IOException {
    String problem = problem("""
        my database:
          use: database in memory
          set: { user: somebody }
        """, "my database");
    assertTrue(problem.contains("set: lending.library.store: catalogue catalogue.yaml: my database: set: 'user' is fixed by company database@2"), problem);
  }

  @Test
  void aSecretIsNeverWrittenDown() throws IOException {
    String problem = problem("""
        my database:
          use: company database@2
          set: { address: "mem:mine-{part}", password: geheim }
        """, "my database");
    assertTrue(problem.contains("my database: set: 'password' is a secret, so name where it comes from with { secret: NAME }"), problem);
    assertTrue(problem.contains("my database: still open: password"), problem);
  }

  @Test
  void aSecretThatIsNotThereStopsTheStart() throws IOException {
    String problem = problem("""
        my database:
          use: company database@2
          set: { address: "mem:mine-{part}", password: { secret: NOWHERE } }
        """, "my database");
    assertTrue(problem.contains("my database: the secret 'NOWHERE' for password is not there"), problem);
  }

  @Test
  void whatIsStillOpenCannotBeChosen() throws IOException {
    String problem = problem("", "company database@2");
    assertTrue(problem.contains("company database@2: still open: address, password"), problem);
  }

  @Test
  void aSettingThatDoesNotExistIsAMistake() throws IOException {
    String problem = problem("""
        my database:
          use: database in memory
          default: { adress: "mem:x" }
        """, "my database");
    assertTrue(problem.contains("my database: default: there is no slot 'adress', known are [address, password, user]"), problem);
  }

  @Test
  void aBlockedVersionCannotBeUsedAnyMore() throws IOException {
    String problem = problem("""
        company database@1:
          use: h2 database
          blocked: it keeps no rule for the user, use company database@2
        old database:
          use: company database@1
          set: { address: "mem:old-{part}", password: { secret: LENDING_DATABASE_PASSWORD } }
        """, "old database");
    assertTrue(problem.contains("old database: 'company database@1' is blocked: it keeps no rule for the user, use company database@2"), problem);
  }

  @Test
  void aBlueprintNeedsItsCode() throws IOException {
    String problem = problem("""
        file store:
          offers: store
          slots: { folder: { type: text, default: data } }
        """, "file store");
    assertTrue(problem.contains("file store: the blueprint 'file store' has no code, give it with blueprint"), problem);
  }

  @Test
  void aCatalogueFileIsCheckedWhenItIsRead() throws IOException {
    Path file = Files.writeString(directory.resolve("catalogue.yaml"), """
        nothing: {}
        wraps nobody: { use: somebody }
        cache: { offers: cache }
        typed: { offers: store, slots: { size: { type: big } } }
        """);
    String problem = assertThrows(IllegalArgumentException.class, () -> Catalogue.read(file)).getMessage();
    assertTrue(problem.contains("nothing: an entry is a blueprint with offers, or it wraps another entry with use"), problem);
    assertTrue(problem.contains("wraps nobody: there is no entry 'somebody' to use"), problem);
    assertTrue(problem.contains("cache: 'cache' is no contract of an open place"), problem);
    assertTrue(problem.contains("typed: slot 'size' needs a type, one of [number, secret, text]"), problem);
  }

  @Test
  void theKitProposesThePlaceWhereTheApplicationRuns() throws Exception {
    Path folder = Files.createDirectories(directory.resolve("somewhere"));
    Kit.Proposal proposal = Kit.propose(EXAMPLES.resolve("lending/weave.yaml"), folder, catalogue(LOCAL.resolve("catalogue.yaml")));
    assertEquals(java.util.List.of(), proposal.questions());
    assertTrue(proposal.weave().contains("lending.library.store: database in memory"), proposal.weave());
    Path weave = Files.writeString(folder.resolve("weave.yaml"), proposal.weave());
    try (Server server = new Server(0, Weaver.application(weave, catalogue(LOCAL.resolve("catalogue.yaml")), CatalogueTest::code))) {
      assertEquals(200, java.net.http.HttpClient.newHttpClient().send(
          java.net.http.HttpRequest.newBuilder(server.uri().resolve("/library/books")).build(),
          java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode());
    }
  }

  @Test
  void theKitSaysWhatIsLeftToDecide() throws Exception {
    Path file = Files.writeString(directory.resolve("catalogue.yaml"), Files.readString(LOCAL.resolve("catalogue.yaml")) + """
        another database:
          use: company database@2
          set: { address: "mem:other-{part}", password: { secret: LENDING_DATABASE_PASSWORD } }
        """);
    Kit.Proposal proposal = Kit.propose(EXAMPLES.resolve("lending/weave.yaml"), directory, catalogue(file));
    assertEquals(2, proposal.questions().size(), proposal.questions().toString());
    assertTrue(proposal.questions().getFirst().contains("choose one of [another database, database in memory]"), proposal.questions().toString());
    assertTrue(proposal.weave().contains("http: rest") && proposal.weave().contains("# lending.library.store: choose one of"), proposal.weave());
    String whole = Files.readString(LOCAL.resolve("catalogue.yaml"));
    Path company = Files.writeString(directory.resolve("company.yaml"), whole.substring(0, whole.indexOf("# The place where it runs")));
    Kit.Proposal bare = Kit.propose(EXAMPLES.resolve("lending/weave.yaml"), directory, catalogue(company));
    assertTrue(bare.questions().stream().anyMatch(question -> question.contains("is not ready")), bare.questions().toString());
  }
}
