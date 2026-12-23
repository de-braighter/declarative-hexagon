package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Description;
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
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An application says what it offers and what it needs, and a weave file can hide what is nobody else's business. */
class DescriptionTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final String PARTS = """
      parts:
        library: { use: %s, at: /library }
        desk: { use: %s, at: /desk }
      """.formatted(EXAMPLES.resolve("library/weave.yaml"), EXAMPLES.resolve("desk/weave.yaml"));

  @TempDir Path directory;

  private Path weave(String content) throws IOException {
    return Files.writeString(directory.resolve("weave.yaml"), content);
  }

  /** The weave file of an example with something added to one of its resources or to the file. */
  private Path changed(String example, String from, String to) throws IOException {
    Path source = EXAMPLES.resolve(example);
    String weave = Files.readString(source.resolve("weave.yaml"));
    assertTrue(weave.contains(from));
    return weave(weave.replace(from, to).replace("openapi.yaml", source.resolve("openapi.yaml").toString())
        .replace("asyncapi.yaml", source.resolve("asyncapi.yaml").toString())
        .replace("../pickup-point/weave.yaml", EXAMPLES.resolve("pickup-point/weave.yaml").toString()));
  }

  private String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> Weaver.describe(weave)).getMessage();
  }

  @Test
  void theLibraryCanDoWithoutTheDesk() throws IOException {
    Description library = Weaver.describe(EXAMPLES.resolve("library/weave.yaml"));
    assertTrue(library.calls().containsAll(List.of("GET /books", "POST /loans", "POST /loans/{id}/approve", "POST /loans/{id}/return")));
    assertEquals(Set.of("loan.approved", "loan.returned"), library.sends());
    // A book can be returned with a call as well, so nobody has to send the message.
    assertEquals(Set.of(), library.required());
    assertEquals(Set.of("desk.book-returned"), library.optional());
  }

  @Test
  void theDeskNeedsSomebodyWhoApprovesLoans() throws IOException {
    Description desk = Weaver.describe(EXAMPLES.resolve("desk/weave.yaml"));
    assertFalse(desk.calls().contains("POST /pickups"));
    // A pickup comes into being by the message only.
    assertEquals(Set.of("loan.approved"), desk.required());
    assertEquals(Set.of("desk.book-returned"), desk.sends());
  }

  @Test
  void theWeaveFileHasTheLastWordOnWhatIsRequired() throws IOException {
    Path optional = changed("desk", "    receive:\n", "    required: { loan.approved: false }\n    receive:\n");
    assertEquals(Set.of("loan.approved"), Weaver.describe(optional).optional());

    Path required = changed("library", "    receive:\n", "    required: { desk.book-returned: true }\n    receive:\n");
    assertEquals(Set.of("desk.book-returned"), Weaver.describe(required).required());

    Path unknown = changed("desk", "    receive:\n", "    required: { loan.aproved: false }\n    receive:\n");
    assertTrue(problem(unknown).contains("/pickups: required: 'loan.aproved' is not a message this resource receives"));
  }

  @Test
  void partsFindEachOtherAndTheRestIsOffered() throws IOException {
    Description lending = Weaver.describe(weave(PARTS));
    assertTrue(lending.calls().containsAll(List.of("POST /library/loans/{id}/approve", "GET /desk/pickups/{id}")));
    assertEquals(Set.of("desk.book-returned", "loan.approved", "loan.returned"), lending.sends());
    assertEquals(List.of(), lending.needs());
    assertEquals(List.of("desk -> desk.book-returned -> library /loans", "library -> loan.approved -> desk /pickups"),
        lending.wired().stream().sorted().toList());
  }

  @Test
  void theExampleKeepsTheApprovalToItself() throws IOException {
    Description lending = Weaver.describe(EXAMPLES.resolve("lending/weave.yaml"));
    assertEquals(Set.of("desk.book-returned", "loan.returned"), lending.sends());
    assertEquals(Set.of(), lending.required());
  }

  @Test
  void aHiddenCallIsNotOfferedAndNotAnswered() throws Exception {
    Path weave = weave(PARTS + """
        hide:
          - /library/members
          - POST /library/loans/{id}/reject
          - DELETE /library/books/{id}
        """);
    Description lending = Weaver.describe(weave);
    assertTrue(lending.calls().stream().noneMatch(call -> call.contains("/library/members")));
    assertFalse(lending.calls().contains("POST /library/loans/{id}/reject"));
    assertTrue(lending.hidden().containsAll(List.of("GET /library/members", "GET /library/members/{id}", "DELETE /library/books/{id}")));

    InMemoryBroker broker = new InMemoryBroker();
    var plain = Start.registries(UUID.randomUUID().toString(), broker);
    Function<String, Registry> registries = part -> part.equals("library") ? Library.code(plain.apply(part)) : plain.apply(part);
    try (Server server = new Server(0, Weaver.application(weave, registries))) {
      Http http = new Http(server.uri());
      assertEquals(404, http.send("GET", "/library/members", "").status());
      assertEquals(404, http.send("GET", "/library/members/1", "").status());
      String book = http.send("POST", "/library/books", "{\"title\":\"Momo\",\"author\":\"Michael Ende\"}").body().path("id").asText();
      assertEquals(200, http.send("GET", "/library/books/" + book, "").status());
      var delete = http.send("DELETE", "/library/books/" + book, "");
      assertEquals(405, delete.status());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      assertEquals(404, http.send("POST", "/library/loans/" + id + "/reject", "").status());
      assertEquals(200, http.send("POST", "/library/loans/" + id + "/approve", "").status());
    }
  }

  @Test
  void anApplicationSaysWhatSomebodyHasToBring() throws IOException {
    assertEquals(Set.of("broker", "http", "store"), Weaver.describe(EXAMPLES.resolve("library/weave.yaml")).open());
    // A shop without messages needs no broker.
    assertEquals(Set.of("http", "store"), Weaver.describe(EXAMPLES.resolve("shop/weave.yaml")).open());
  }

  @Test
  void partsShareHttpAndTheBrokerAndKeepTheirStores() throws IOException {
    assertEquals(Set.of("broker", "desk.store", "http", "library.store"),
        Weaver.describe(EXAMPLES.resolve("lending/weave.yaml")).open());

    Files.writeString(Files.createDirectory(directory.resolve("inner")).resolve("weave.yaml"), PARTS);
    Description company = Weaver.describe(weave("parts:\n  lending: { use: inner/weave.yaml, at: /lending }\n"));
    assertEquals(Set.of("broker", "http", "lending.desk.store", "lending.library.store"), company.open());
  }

  @Test
  void theStartSaysWhichPlacesAreStillOpen() throws IOException {
    Path lending = EXAMPLES.resolve("lending/weave.yaml");
    InMemoryBroker broker = new InMemoryBroker();
    var plain = Start.registries(UUID.randomUUID().toString(), broker);
    Function<String, Registry> all = part -> part.equals("library") ? Library.code(plain.apply(part)) : plain.apply(part);
    assertEquals(Set.of(), Weaver.open(lending, all));

    // Nobody brought anything for the desk.
    Function<String, Registry> withoutDesk = part -> part.equals("desk") ? null : all.apply(part);
    assertEquals(Set.of("broker", "desk.store", "http"), Weaver.open(lending, withoutDesk));
    String problem = assertThrows(IllegalArgumentException.class, () -> Weaver.check(lending, withoutDesk)).getMessage();
    assertTrue(problem.contains("part 'desk' has no registry of its own"), problem);
    assertTrue(problem.contains("Still open: broker, desk.store, http."), problem);

    // The library has a store and nobody who carries its messages.
    Function<String, Registry> withoutBroker = part -> part.equals("library")
        ? new Registry(cloud.debraighter.hexagon.rest.RestDelegate.aspect(), cloud.debraighter.hexagon.crud.CrudDelegate.aspect(),
            cloud.debraighter.hexagon.approval.ApprovalDelegate.aspect(),
            cloud.debraighter.hexagon.sql.SqlStoreDelegate.aspect(dataSource()))
        : all.apply(part);
    assertEquals(Set.of("broker"), Weaver.open(lending, withoutBroker));
  }

  private static javax.sql.DataSource dataSource() {
    org.h2.jdbcx.JdbcDataSource dataSource = new org.h2.jdbcx.JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    return dataSource;
  }

  @Test
  void aHiddenMessageStaysInside() throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    try (Server server = cloud.debraighter.hexagon.lending.Lending.start(0, EXAMPLES.resolve("lending/weave.yaml"),
        UUID.randomUUID().toString(), broker)) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      http.send("POST", "/library/loans/" + id + "/approve", "");

      // The desk has heard it, and nobody outside has.
      assertEquals("waiting", http.send("GET", "/desk/pickups/" + id, "").body().path("status").asText());
      assertEquals(List.of(), broker.published("loan.approved"));
      assertEquals(1, broker.published("lending.inside.loan.approved").size());

      // Nobody outside can tell the desk that a loan was approved.
      broker.publish("loan.approved", new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
          .put("id", "forged").put("bookId", "book-1").put("memberId", "member-1").put("days", 14).put("status", "active"));
      assertEquals(404, http.send("GET", "/desk/pickups/forged", "").status());

      // What is not hidden still goes out.
      http.send("POST", "/desk/pickups/" + id + "/collect", "");
      http.send("POST", "/desk/pickups/" + id + "/return", "");
      assertEquals(1, broker.published("loan.returned").size());
    }
  }

  @Test
  void whatIsHiddenInAPartStaysHiddenOneLevelUp() throws IOException {
    Path inner = Files.writeString(Files.createDirectory(directory.resolve("inner")).resolve("weave.yaml"),
        PARTS + "hide: [/library/members]\n");
    Description company = Weaver.describe(weave("parts:\n  lending: { use: inner/weave.yaml, at: /lending }\n"));
    assertTrue(company.calls().contains("GET /lending/library/books"));
    assertFalse(company.calls().contains("GET /lending/library/members"));
    assertTrue(company.hidden().contains("GET /lending/library/members"));
  }

  @Test
  void hidingTheCallMakesTheMessageRequired() throws IOException {
    Path weave = changed("library", "resources:", "hide: [\"POST /loans/{id}/return\"]\nresources:");
    assertEquals(Set.of("desk.book-returned"), Weaver.describe(weave).required());
  }

  @Test
  void anEntryThatHidesNothingIsAMistake() throws IOException {
    String problem = problem(weave(PARTS + "hide: [\"POST /library/loans/{id}/retrun\", loan.aproved]\n"));
    assertTrue(problem.contains("hide: 'POST /library/loans/{id}/retrun' matches no call"), problem);
    assertTrue(problem.contains("hide: 'loan.aproved' matches no message"), problem);
  }

  @Test
  void aMessageSomebodyNeedsCannotBeHidden() throws IOException {
    String problem = problem(changed("desk", "resources:", "hide: [loan.approved]\nresources:"));
    assertTrue(problem.contains("hide: 'loan.approved' is hidden, but /pickups needs it and nobody inside sends it"), problem);
  }
}
