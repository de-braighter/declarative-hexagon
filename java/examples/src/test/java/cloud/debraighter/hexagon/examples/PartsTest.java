package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.lending.Lending;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An application may be made of applications. A part stays what it is and does not know that it is a part. */
class PartsTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final String LOAN = "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}";

  @TempDir Path directory;
  private final InMemoryBroker broker = new InMemoryBroker();

  private static String use(String example) {
    return "{ use: " + EXAMPLES.resolve(example + "/weave.yaml");
  }

  private Path weave(String parts) throws IOException {
    return Files.writeString(directory.resolve("weave.yaml"), "parts:\n" + parts.stripIndent().indent(2));
  }

  /** Every part its own registry, and the library with the code it brings. */
  private Function<String, Registry> registries() {
    var plain = Start.registries(UUID.randomUUID().toString(), broker);
    return part -> part.endsWith("library") ? Library.code(plain.apply(part)) : plain.apply(part);
  }

  private String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> Weaver.application(weave, registries())).getMessage();
  }

  @Test
  void aLoanTravelsToTheDeskAndBackInsideOneApplication() throws Exception {
    try (Server server = Lending.start(0, EXAMPLES.resolve("lending/weave.yaml"), UUID.randomUUID().toString(), broker)) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/library/loans", LOAN).body().path("id").asText();
      assertEquals(404, http.send("GET", "/desk/pickups/" + id, "").status());

      http.send("POST", "/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/desk/pickups/" + id, "").body().path("status").asText());

      http.send("POST", "/desk/pickups/" + id + "/collect", "");
      http.send("POST", "/desk/pickups/" + id + "/return", "");
      assertEquals("returned", http.send("GET", "/library/loans/" + id, "").body().path("status").asText());
    }
  }

  @Test
  void aPartKeepsItsCodeAndAnswersOnlyAtItsPlace() throws Exception {
    try (Server server = Lending.start(0, EXAMPLES.resolve("lending/weave.yaml"), UUID.randomUUID().toString(), broker)) {
      Http http = new Http(server.uri());
      assertEquals(422, http.send("POST", "/library/loans", LOAN.replace("14", "61")).status());
      assertEquals(404, http.send("GET", "/loans", "").status());
      assertEquals(404, http.send("GET", "/library", "").status());
      assertEquals("No resource at /library/nothing", http.send("GET", "/library/nothing", "").body().path("detail").asText());
      assertEquals("The contract does not offer DELETE /desk/pickups",
          http.send("DELETE", "/desk/pickups", "").body().path("detail").asText());
    }
  }

  @Test
  void everyPartKeepsItsOwnStore() throws Exception {
    Path weave = weave("""
        catalog: %s, at: /catalog }
        sales: %s, at: /sales }
        warehouse: %s, at: /warehouse }
        billing: %s, at: /billing }
        """.formatted(use("masterdata/catalog"), use("masterdata/sales"), use("masterdata/warehouse"), use("masterdata/billing")));
    try (Server server = new Server(0, Weaver.application(weave, registries()))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/catalog/products", "{\"name\":\"Lamp\",\"sku\":\"L-100\"}").body().path("id").asText();
      // Four tables of the same name, one in the store of each part.
      for (String copy : new String[] {"sales", "warehouse", "billing"}) {
        assertEquals("Lamp", http.send("GET", "/" + copy + "/products/" + id, "").body().path("name").asText());
        assertEquals(405, http.send("POST", "/" + copy + "/products", "{\"name\":\"Chair\"}").status());
      }
      http.send("DELETE", "/catalog/products/" + id, "");
      assertEquals(404, http.send("GET", "/billing/products/" + id, "").status());
    }
  }

  @Test
  void aPartWithoutAPlaceKeepsItsPaths() throws Exception {
    Path weave = weave("""
        library: %s }
        desk: %s }
        """.formatted(use("library"), use("desk")));
    try (Server server = new Server(0, Weaver.application(weave, registries()))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/loans", LOAN).body().path("id").asText();
      http.send("POST", "/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/pickups/" + id, "").body().path("status").asText());
    }
  }

  @Test
  void aPartMayBeMadeOfParts() throws Exception {
    Path weave = weave("""
        lending: %s, at: /lending }
        catalog: %s, at: /catalog }
        """.formatted(use("lending"), use("masterdata/catalog")));
    try (Server server = new Server(0, Weaver.application(weave, registries()))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/lending/library/loans", LOAN).body().path("id").asText();
      http.send("POST", "/lending/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/lending/desk/pickups/" + id, "").body().path("status").asText());
      assertEquals(200, http.send("GET", "/catalog/products", "").status());
      assertEquals("No resource at /lending/desk/nothing",
          http.send("GET", "/lending/desk/nothing", "").body().path("detail").asText());
    }
  }

  @Test
  void twoPartsCannotOfferTheSamePath() throws IOException {
    String problem = problem(weave("""
        catalog: %s }
        sales: %s }
        """.formatted(use("masterdata/catalog"), use("masterdata/sales"))));
    assertTrue(problem.contains("/products: part catalog and part sales both offer it, so give one of them a place of its own with at"), problem);
  }

  @Test
  void aPlaceCannotLieInsideAnother() throws IOException {
    String problem = problem(weave("""
        catalog: %s, at: /shop }
        sales: %s, at: /shop/sales }
        """.formatted(use("masterdata/catalog"), use("masterdata/sales"))));
    assertTrue(problem.contains("/shop/sales of part sales and /shop of part catalog would answer the same requests"), problem);
  }

  @Test
  void aFileCannotBeAPartOfItself() throws IOException {
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "parts:\n  me: { use: weave.yaml }\n");
    assertTrue(problem(weave).contains("parts.me: the file would be a part of itself"));
    assertTrue(problem(weave("nobody: { use: nobody/weave.yaml }")).contains("parts.nobody: there is no weave file at "));
    assertTrue(problem(weave("desk: %s, at: desk }".formatted(use("desk")))).contains("at"));
  }

  @Test
  void everyPartNeedsARegistryOfItsOwn() {
    Path weave = EXAMPLES.resolve("lending/weave.yaml");
    String problem = assertThrows(IllegalArgumentException.class,
        () -> Weaver.application(weave, Start.registry("one-for-all", broker))).getMessage();
    assertTrue(problem.contains("part 'library' has no registry of its own"), problem);
  }

  @Test
  void theCheckReachesIntoEveryPart() {
    Path weave = EXAMPLES.resolve("lending/weave.yaml");
    assertDoesNotThrow(() -> Weaver.check(weave, registries()));
    String problem = assertThrows(IllegalArgumentException.class,
        () -> Weaver.check(weave, Start.registries("check", broker))).getMessage();
    assertTrue(problem.contains("library") && problem.contains("hook 'atMostFourWeeks' is not registered"), problem);
  }
}
