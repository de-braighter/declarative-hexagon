package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An application may be made of applications. A part stays what it is and does not know that it is a part. Every
 * build of the Declarative Hexagon must pass these tests; each build starts the application in its own way.
 */
abstract class PartsSuite {
  static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final String LOAN = "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}";

  @TempDir Path directory;

  /** An application that runs, reached at its address, until it is closed. */
  interface Running extends AutoCloseable {
    URI uri();
  }

  /**
   * Starts the application of the weave file.
   *
   * @param libraryParts the names of the parts that bring the library's code, such as lending.library
   */
  abstract Running start(Path weave, List<String> libraryParts) throws Exception;

  /** The text of the problems for which the build does not start the application of the weave file. */
  abstract String problem(Path weave) throws Exception;

  /** The same where no part brings code of its own. */
  abstract String problemWithoutCode(Path weave) throws Exception;

  private static String use(String example) {
    return "{ use: " + EXAMPLES.resolve(example + "/weave.yaml");
  }

  private Path weave(String parts) throws IOException {
    return Files.writeString(directory.resolve("weave.yaml"), "parts:\n" + parts.stripIndent().indent(2));
  }

  @Test
  void aLoanTravelsToTheDeskAndBackInsideOneApplication() throws Exception {
    try (Running running = start(EXAMPLES.resolve("lending/weave.yaml"), List.of("library"))) {
      Http http = new Http(running.uri());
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
    try (Running running = start(EXAMPLES.resolve("lending/weave.yaml"), List.of("library"))) {
      Http http = new Http(running.uri());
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
    try (Running running = start(weave, List.of())) {
      Http http = new Http(running.uri());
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
    try (Running running = start(weave, List.of("library"))) {
      Http http = new Http(running.uri());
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
    try (Running running = start(weave, List.of("lending.library"))) {
      Http http = new Http(running.uri());
      String id = http.send("POST", "/lending/library/loans", LOAN).body().path("id").asText();
      http.send("POST", "/lending/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/lending/desk/pickups/" + id, "").body().path("status").asText());
      assertEquals(200, http.send("GET", "/catalog/products", "").status());
      assertEquals("No resource at /lending/desk/nothing",
          http.send("GET", "/lending/desk/nothing", "").body().path("detail").asText());
    }
  }

  @Test
  void aHiddenCallAnswersAsIfNobodyHadIt() throws Exception {
    Path weave = Files.writeString(directory.resolve("weave.yaml"), """
        parts:
          library: %s, at: /library }
          desk: %s, at: /desk }
        hide:
          - /library/members
          - DELETE /library/books/{id}
          - POST /library/loans/{id}/reject
        """.formatted(use("library"), use("desk")));
    try (Running running = start(weave, List.of("library"))) {
      Http http = new Http(running.uri());
      assertEquals(404, http.send("GET", "/library/members", "").status());
      assertEquals("No resource at /library/members/1",
          http.send("GET", "/library/members/1", "").body().path("detail").asText());
      String book = http.send("POST", "/library/books", "{\"title\":\"Momo\",\"author\":\"Michael Ende\"}").body().path("id").asText();
      assertEquals(200, http.send("GET", "/library/books/" + book, "").status());
      var delete = http.send("DELETE", "/library/books/" + book, "");
      assertEquals(405, delete.status());
      assertEquals("GET, PUT", delete.headers().firstValue("Allow").orElse(""));
      String id = http.send("POST", "/library/loans", LOAN).body().path("id").asText();
      assertEquals(404, http.send("POST", "/library/loans/" + id + "/reject", "").status());
      assertEquals(200, http.send("POST", "/library/loans/" + id + "/approve", "").status());
    }
  }

  @Test
  void twoPartsCannotOfferTheSamePath() throws Exception {
    String problem = problem(weave("""
        catalog: %s }
        sales: %s }
        """.formatted(use("masterdata/catalog"), use("masterdata/sales"))));
    assertTrue(problem.contains("/products: part catalog and part sales both offer it, so give one of them a place of its own with at"), problem);
  }

  @Test
  void aPlaceCannotLieInsideAnother() throws Exception {
    String problem = problem(weave("""
        catalog: %s, at: /shop }
        sales: %s, at: /shop/sales }
        """.formatted(use("masterdata/catalog"), use("masterdata/sales"))));
    assertTrue(problem.contains("/shop/sales of part sales and /shop of part catalog would answer the same requests"), problem);
  }

  @Test
  void aContractCannotRunAsAPart() throws Exception {
    String contract = problem(weave("""
        library: %s, at: /library }
        desk: %s, at: /desk }
        """.formatted(use("library"), use("pickup-point"))));
    assertTrue(contract.contains("pickup-point/weave.yaml:\n- part 'desk' is a contract: it says what holds and has no inside,"
        + " so it cannot run. Run an application that implements it"), contract);
    String open = problem(weave("""
        library: %s, at: /library }
        desk: { contract: %s, at: /desk }
        """.formatted(use("library"), EXAMPLES.resolve("pickup-point/weave.yaml"))));
    assertTrue(open.contains("- part 'desk' is still open: it asks for an application that keeps this contract."
        + " Choose one with set"), open);
    String noContract = problem(weave("desk: { contract: %s }".formatted(EXAMPLES.resolve("desk/weave.yaml"))));
    assertTrue(noContract.contains("- parts.desk: contract names " + EXAMPLES.resolve("desk/weave.yaml")
        + ", which is no contract. Take it with use"), noContract);
  }

  /** The start brings what a developer's machine has: a database in memory, a broker in the process, and REST. */
  @Test
  void aPlaceWhereItRunsChoosesWithSet() throws Exception {
    try (var running = start(EXAMPLES.resolve("lending-local/weave.yaml"), List.of("lending.library"))) {
      Http http = new Http(running.uri());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      assertEquals(200, http.send("POST", "/library/loans/" + id + "/approve", "").status());
      assertEquals(200, http.send("GET", "/desk/pickups/" + id, "").status());
    }
  }

  @Test
  void aChoiceThatTheStartDoesNotHaveIsNamed() throws Exception {
    String problem = problem(Files.writeString(directory.resolve("chosen.yaml"), "parts:\n  library: " + use("library") + " }\n"
        + "set: { broker: database in memory, http: rset, library.store: database in memory }\n"));
    assertTrue(problem.contains("- set: broker takes a broker, and 'database in memory' is a store\n"
        + "- set: the catalogue has no 'rset' for http, known are [broker in the process, database in memory, rest]"), problem);
  }

  @Test
  void theFirstFileWithAProblemIsNamed() throws Exception {
    Path desk = Files.createDirectories(directory.resolve("desk"));
    Files.writeString(desk.resolve("weave.yaml"), Files.readString(EXAMPLES.resolve("desk/weave.yaml"))
        .replace("openapi.yaml", EXAMPLES.resolve("desk/openapi.yaml").toString())
        .replace("asyncapi.yaml", EXAMPLES.resolve("desk/asyncapi.yaml").toString())
        .replace("../pickup-point/weave.yaml", EXAMPLES.resolve("pickup-point/weave.yaml").toString())
        + "\n  /nothing: {}\n");
    String problem = problemWithoutCode(weave("""
        library: %s, at: /library }
        desk: { use: desk/weave.yaml, at: /desk }
        """.formatted(use("library"))));
    assertTrue(problem.contains("library/weave.yaml:\n- /loans: hook 'atMostFourWeeks' is not registered, known are []"), problem);
  }

  @Test
  void aFileCannotBeAPartOfItself() throws Exception {
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "parts:\n  me: { use: weave.yaml }\n");
    assertTrue(problem(weave).contains("parts.me: the file would be a part of itself"));
    assertTrue(problem(weave("nobody: { use: nobody/weave.yaml }")).contains("parts.nobody: there is no weave file at "));
    assertTrue(problem(weave("desk: %s, at: desk }".formatted(use("desk")))).contains("at"));
  }
}
