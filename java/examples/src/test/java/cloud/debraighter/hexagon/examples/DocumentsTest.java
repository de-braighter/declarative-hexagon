package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.documents.DeclaredDocuments;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The documents of the invoices example are read with the contract: a path that the item does not hold is a mistake of the start. */
class DocumentsTest {
  private static final Path INVOICES = Path.of("../../example/invoices").toAbsolutePath();
  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir Path directory;

  private static Registry registry(DeclaredDocuments documents) {
    return Start.registry("documents", new InMemoryBroker()).with(documents.aspect());
  }

  /** The example with another documents.yaml. */
  private Path exampleWith(String documents) throws IOException {
    for (String file : List.of("weave.yaml", "openapi.yaml")) Files.copy(INVOICES.resolve(file), directory.resolve(file), StandardCopyOption.REPLACE_EXISTING);
    Files.writeString(directory.resolve("documents.yaml"), documents);
    return directory.resolve("weave.yaml");
  }

  private String mistakeOf(String documents) throws IOException {
    Path weave = exampleWith(documents);
    return assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, registry(new DeclaredDocuments()))).getMessage();
  }

  @SuppressWarnings("unchecked") // the model holds lists of maps
  private static List<Map<String, Object>> blocks(Map<String, Object> model) {
    return (List<Map<String, Object>>) model.get("blocks");
  }

  private static List<Object> kinds(Map<String, Object> model) {
    return blocks(model).stream().map(block -> block.get("kind")).toList();
  }

  private static ObjectNode invoice() throws IOException {
    return (ObjectNode) JSON.readTree("""
        {"id": "1", "number": "2026-007", "date": "2026-12-23", "customer": "Ada", "total": 61.5}""");
  }

  @Test
  void theDocumentsOfTheExampleFitItsContract() throws IOException {
    DeclaredDocuments documents = new DeclaredDocuments();
    assertDoesNotThrow(() -> Weaver.check(INVOICES.resolve("weave.yaml"), registry(documents)));
    assertEquals(List.of("/customers", "/invoices"), documents.paths());

    ObjectNode invoice = invoice();
    Map<String, Object> model = documents.model("/invoices", invoice);
    assertEquals("Invoice 2026-007", model.get("title"));
    // The contract does not require a note, and this invoice has none: the block is left out.
    assertEquals(List.of("heading", "fields"), kinds(model));
    String fields = JSON.writeValueAsString(blocks(model).get(1));
    assertTrue(fields.contains("\"value\":61.5,\"format\":\"money\""), fields);
    invoice.put("note", "Thank you.");
    assertEquals(List.of("heading", "fields", "paragraph"), kinds(documents.model("/invoices", invoice)));
  }

  @Test
  void anEmptyEntryIsTheDefaultDocumentAndAnAbsentPropertyIsAnEmptyField() throws IOException {
    DeclaredDocuments documents = new DeclaredDocuments();
    Weaver.check(INVOICES.resolve("weave.yaml"), registry(documents));
    // The contract does not require an email, and this customer has none.
    Map<String, Object> model = documents.model("/customers", JSON.createObjectNode().put("id", "1").put("name", "Ada"));
    assertEquals("Customer", model.get("title"));
    String fields = JSON.writeValueAsString(blocks(model).get(0));
    assertTrue(fields.contains("\"label\":\"Name\""), fields);
    assertTrue(fields.contains("\"label\":\"Email\""), fields);
    assertTrue(fields.contains("Ada"), fields);
  }

  @Test
  void aPathThatTheItemDoesNotHoldIsAMistakeOfTheStart() throws IOException {
    String mistake = mistakeOf("documents:\n  /invoices:\n    body:\n      - x\n      - fields: { Number: numbr }\n");
    assertTrue(mistake.contains("documents: /invoices: body[2]: \"numbr\" is not in the shape of the data"), mistake);
  }

  @Test
  void aPathInABranchThatNoItemMayReachIsCheckedToo() throws IOException {
    String mistake = mistakeOf("documents:\n  /invoices:\n    body:\n      - if: total > 1000000\n        text: '{nota}'\n");
    assertTrue(mistake.contains("documents: /invoices: body[1]: \"nota\" is not in the shape of the data"), mistake);
  }

  @Test
  void aDocumentThatComputesIsRefusedSinceARuleComputes() throws IOException {
    String mistake = mistakeOf("documents:\n  /invoices:\n    body:\n      - fields: { Net: total / 1.081 }\n");
    assertTrue(mistake.contains("documents: /invoices: body[1]: expression \"total / 1.081\": the core computes no value, so the data must hold it"), mistake);
  }

  @Test
  void aTableNeedsAListOfTheContract() throws IOException {
    String mistake = mistakeOf("documents:\n  /invoices:\n    body:\n      - table: number\n");
    assertTrue(mistake.contains("documents: /invoices: body[1]: \"number\" is not a list in the shape of the data"), mistake);
  }

  @Test
  void aDocumentOfNoResourceAndAnUnknownKeyAreMistakes() throws IOException {
    assertTrue(mistakeOf("documents:\n  /nowhere: {}\n").contains("documents: /nowhere: the contract has no such resource"));
    assertTrue(mistakeOf("documents:\n  /invoices:\n    sum: Amount\n").contains("documents: "));
  }

  @Test
  void aWeaveFileThatNamesDocumentsNeedsTheirAspect() {
    Registry without = Start.registry("documents-none", new InMemoryBroker()).documents(null);
    String mistake = assertThrows(IllegalArgumentException.class, () -> Weaver.check(INVOICES.resolve("weave.yaml"), without)).getMessage();
    assertTrue(mistake.contains("documents needs the documents aspect in the registry"), mistake);
  }
}
