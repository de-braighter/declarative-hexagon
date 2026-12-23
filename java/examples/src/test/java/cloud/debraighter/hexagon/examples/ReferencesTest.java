package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Declarations;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A contract may borrow from another file. What it borrows is described once and means the same in both. */
class ReferencesTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath();
  private static final String HEAD = """
      openapi: 3.1.0
      info: { title: Test, version: 1.0.0 }
      paths: {}
      components:
        schemas:
      """;

  @TempDir Path directory;
  private Path owner;
  private Path borrower;

  @BeforeEach
  void files() throws IOException {
    owner = Files.createDirectories(directory.resolve("owner")).resolve("openapi.yaml");
    borrower = Files.createDirectories(directory.resolve("borrower")).resolve("openapi.yaml");
    write(owner, """
            Loan:
              type: object
              properties:
                id: { type: string, readOnly: true }
                days: { $ref: "#/components/schemas/Days" }
            Days: { type: integer, minimum: 1 }
        """);
  }

  private static void write(Path file, String schemas) throws IOException {
    Files.writeString(file, HEAD + schemas.stripIndent().indent(4));
  }

  private JsonNode schemas(String ofBorrower) throws IOException {
    write(borrower, ofBorrower);
    return Declarations.contract(borrower).path("components").path("schemas");
  }

  private String problem(String ofBorrower) {
    return assertThrows(IllegalArgumentException.class, () -> schemas(ofBorrower)).getMessage();
  }

  @Test
  void aBorrowedPropertyIsPutInItsPlace() throws IOException {
    JsonNode pickup = schemas("""
        Pickup:
          type: object
          properties:
            id: { $ref: "../owner/openapi.yaml#/components/schemas/Loan/properties/id" }
            note: { type: string }
        """).path("Pickup").path("properties");
    assertEquals("{\"type\":\"string\",\"readOnly\":true}", pickup.path("id").toString());
    assertEquals("{\"type\":\"string\"}", pickup.path("note").toString());
  }

  @Test
  void whatIsBorrowedBringsAlongWhatItRefersTo() throws IOException {
    JsonNode loan = schemas("""
        Loan: { $ref: "../owner/openapi.yaml#/components/schemas/Loan" }
        """).path("Loan");
    assertEquals("{\"type\":\"integer\",\"minimum\":1}", loan.path("properties").path("days").toString());
  }

  @Test
  void aReferenceInsideTheContractStaysAsItIs() throws IOException {
    JsonNode schemas = schemas("""
        Pickup:
          type: object
          properties:
            note: { $ref: "#/components/schemas/Note" }
        Note: { type: string }
        """);
    assertEquals("#/components/schemas/Note", schemas.at("/Pickup/properties/note/$ref").asText());
  }

  @Test
  void aReferenceToNothingIsReported() {
    assertTrue(problem("""
        Pickup: { $ref: "../owner/openapi.yaml#/components/schemas/Lone" }
        """).contains("$ref ../owner/openapi.yaml#/components/schemas/Lone in openapi.yaml: nothing is there"));
    assertTrue(problem("""
        Pickup: { $ref: "../nobody/openapi.yaml#/components/schemas/Loan" }
        """).contains("the file cannot be read"));
    assertTrue(problem("""
        Pickup: { $ref: "../owner/openapi.yaml#components" }
        """).contains("what follows # must be empty or start with /"));
  }

  @Test
  void aBorrowedThingCannotBeChangedOnTheWay() {
    assertTrue(problem("""
        Pickup:
          type: object
          properties:
            id: { $ref: "../owner/openapi.yaml#/components/schemas/Loan/properties/id", minLength: 5 }
        """).contains("has [minLength] beside it, which would change what the other file describes"));
  }

  @Test
  void aCircleIsReported() throws IOException {
    write(owner, """
        Loan: { $ref: "../borrower/openapi.yaml#/components/schemas/Pickup" }
        """);
    assertTrue(problem("""
        Pickup: { $ref: "../owner/openapi.yaml#/components/schemas/Loan" }
        """).contains("leads back to itself"));
  }

  @Test
  void theDeskMeansTheLoanOfTheLibrary() throws IOException {
    JsonNode loan = Declarations.contract(EXAMPLES.resolve("library/openapi.yaml")).at("/components/schemas/Loan/properties");
    JsonNode pickup = Declarations.contract(EXAMPLES.resolve("desk/openapi.yaml")).at("/components/schemas/Pickup/properties");
    for (String shared : new String[] {"id", "bookId", "memberId", "days"}) assertEquals(loan.path(shared), pickup.path(shared));
    assertEquals("waiting", pickup.path("status").path("default").asText());
  }

  @Test
  void aMessageMayBorrowASingleProperty() throws IOException {
    Declarations library = Declarations.read(EXAMPLES.resolve("library/weave.yaml"));
    assertEquals(java.util.List.of(), library.problems());
    assertEquals("{\"type\":\"string\",\"readOnly\":true}",
        library.channels().get("desk.book-returned").payload().at("/properties/id").toString());
  }
}
