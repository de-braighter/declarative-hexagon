package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A contract has an outside and no inside. Applications implement it, and that is checked before the start. */
class ContractOnlyTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath().normalize();
  private static final Path CONTRACT = EXAMPLES.resolve("pickup-point/weave.yaml");

  @TempDir Path directory;

  /** The desk with something changed, implementing the contract of the example. */
  private Path desk(String from, String to) throws IOException {
    Path source = EXAMPLES.resolve("desk");
    String weave = Files.readString(source.resolve("weave.yaml"));
    assertTrue(weave.contains(from));
    return Files.writeString(directory.resolve("weave.yaml"), weave.replace(from, to)
        .replace("openapi: openapi.yaml", "openapi: " + source.resolve("openapi.yaml"))
        .replace("asyncapi: asyncapi.yaml", "asyncapi: " + source.resolve("asyncapi.yaml"))
        .replace("../pickup-point/weave.yaml", CONTRACT.toString()));
  }

  private String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> Weaver.describe(weave)).getMessage();
  }

  @Test
  void aContractSaysWhatHoldsAndLeavesNothingOpen() throws IOException {
    Description contract = Weaver.describe(CONTRACT);
    assertTrue(contract.calls().contains("POST /pickups/{id}/collect"));
    assertEquals(Set.of("desk.book-returned"), contract.sends());
    assertEquals(Set.of("loan.approved"), contract.required());
    assertEquals(Set.of(), contract.open());
  }

  @Test
  void aContractCannotRun() {
    var registries = Start.registries(UUID.randomUUID().toString(), new InMemoryBroker());
    String problem = assertThrows(IllegalArgumentException.class, () -> Weaver.application(CONTRACT, registries)).getMessage();
    assertTrue(problem.contains("this is a contract: it says what holds and has no inside, so it cannot run"), problem);

    Path whole = directory.resolve("weave.yaml");
    assertThrows(IllegalArgumentException.class, () -> Weaver.check(
        Files.writeString(whole, "parts:\n  point: { use: " + CONTRACT + " }\n"), registries));
  }

  @Test
  void theDeskKeepsTheContract() throws IOException {
    Description desk = Weaver.describe(EXAMPLES.resolve("desk/weave.yaml"));
    assertEquals(java.util.List.of(), desk.breaks(Weaver.describe(CONTRACT)));
    Weaver.check(EXAMPLES.resolve("lending/weave.yaml"), Start.registries(UUID.randomUUID().toString(), new InMemoryBroker())
        .andThen(registry -> registry == null ? null : cloud.debraighter.hexagon.library.Library.code(registry)));
  }

  @Test
  void whoOffersLessDoesNotKeepIt() throws IOException {
    String problem = problem(desk("resources:", "hide: [\"POST /pickups/{id}/collect\"]\nresources:"));
    assertTrue(problem.contains("implements " ), problem);
    assertTrue(problem.contains("the contract offers POST /pickups/{id}/collect, and this application does not"), problem);

    problem = problem(desk("    send:\n      return: desk.book-returned\n", ""));
    assertTrue(problem.contains("the contract sends desk.book-returned, and this application does not"), problem);
  }

  @Test
  void whoNeedsMoreDoesNotKeepIt() throws IOException {
    Path library = EXAMPLES.resolve("library");
    Path weave = Files.writeString(directory.resolve("weave.yaml"), Files.readString(library.resolve("weave.yaml"))
        .replace("openapi: openapi.yaml", "openapi: " + library.resolve("openapi.yaml"))
        .replace("asyncapi: asyncapi.yaml", "asyncapi: " + library.resolve("asyncapi.yaml") + "\nimplements: contract.yaml")
        .replace("    receive:\n", "    required: { desk.book-returned: true }\n    receive:\n"));
    // The same library as a contract, in which nobody has to send that a book came back.
    Files.writeString(directory.resolve("contract.yaml"), Files.readString(weave)
        .replace("implements: contract.yaml", "contract: true").replace("    required: { desk.book-returned: true }\n", "")
        .replace("    receive:\n      desk.book-returned: return\n", ""));
    assertTrue(problem(weave).contains("implements contract.yaml: this application needs desk.book-returned, and the contract does not say"));
  }

  @Test
  void aContractThatIsNotThereIsAMistake() throws IOException {
    assertTrue(problem(desk("../pickup-point/weave.yaml", "../pickup-pint/weave.yaml")).contains("implements: there is no weave file at"));
  }
}
