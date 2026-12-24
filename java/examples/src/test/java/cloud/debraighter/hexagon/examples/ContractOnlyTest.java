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

  /** A library that asks for a pickup point and does not say who that is. */
  private Path branch(String set) throws IOException {
    Path inner = directory.resolve("branch");
    if (!Files.exists(inner)) Files.createDirectory(inner);
    Files.writeString(inner.resolve("weave.yaml"), """
        parts:
          library: { use: %s, at: /library }
          point: { contract: %s, at: /point }
        """.formatted(EXAMPLES.resolve("library/weave.yaml"), CONTRACT));
    return Files.writeString(directory.resolve("weave.yaml"), "parts:\n  branch: { use: branch/weave.yaml }\n" + set);
  }

  private java.util.function.Function<String, cloud.debraighter.hexagon.Registry> registries() {
    var plain = Start.registries(UUID.randomUUID().toString(), new InMemoryBroker());
    return part -> part.endsWith("library") ? cloud.debraighter.hexagon.library.Library.code(plain.apply(part)) : plain.apply(part);
  }

  @Test
  void aPartCanBeAskedForByItsContract() throws IOException {
    Description branch = Weaver.describe(directory.resolve(branch("")).resolveSibling("branch/weave.yaml"));
    // The contract says enough to see how the parts fit, before anybody implements it.
    assertTrue(branch.calls().contains("POST /point/pickups/{id}/collect"));
    assertEquals(java.util.List.of(), branch.needs());
    assertEquals(Set.of("broker", "http", "library.store", "point"), branch.open());

    String problem = assertThrows(IllegalArgumentException.class, () -> Weaver.check(branch(""), registries())).getMessage();
    assertTrue(problem.contains("part 'branch.point' is still open: it asks for an application that keeps this contract"), problem);
  }

  @Test
  void setChoosesWhoKeepsTheContract() throws Exception {
    Path weave = branch("set: { branch.point: " + EXAMPLES.resolve("desk/weave.yaml") + " }\n");
    assertEquals(Set.of("broker", "branch.library.store", "branch.point.store", "http"), Weaver.describe(weave).open());

    try (var server = new cloud.debraighter.hexagon.rest.Server(0, Weaver.application(weave, registries()))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/library/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}").body().path("id").asText();
      http.send("POST", "/library/loans/" + id + "/approve", "");
      assertEquals("waiting", http.send("GET", "/point/pickups/" + id, "").body().path("status").asText());
    }
  }

  @Test
  void whoIsChosenHasToKeepTheContract() throws IOException {
    String problem = assertThrows(IllegalArgumentException.class, () -> Weaver.describe(
        branch("set: { branch.point: " + EXAMPLES.resolve("shop/weave.yaml") + " }\n"))).getMessage();
    assertTrue(problem.contains("set: branch.point: "), problem);
    assertTrue(problem.contains("does not keep the contract: the contract offers POST /pickups/{id}/collect, and this application does not"), problem);

    assertTrue(problem(branch("set: { branch.point: " + CONTRACT + " }\n")).contains("is a contract itself, and a contract cannot run"));
    assertTrue(problem(branch("set: { branch.point: nowhere/weave.yaml }\n")).contains("set: branch.point: there is no weave file at"));
    assertTrue(problem(branch("set: { branch.pont: " + EXAMPLES.resolve("desk/weave.yaml") + " }\n")).contains("set: there is no open place 'branch.pont'"));
    assertTrue(problem(branch("set: { branch.library: " + EXAMPLES.resolve("desk/weave.yaml") + " }\n")).contains("set: there is no open place 'branch.library'"));
  }

  @Test
  void onlyAContractCanBeAskedFor() throws IOException {
    Path weave = Files.writeString(directory.resolve("weave.yaml"),
        "parts:\n  point: { contract: " + EXAMPLES.resolve("desk/weave.yaml") + " }\n");
    assertTrue(problem(weave).contains("which is no contract. Take it with use"));
  }

  /** A contract like the one of the example, with something changed in its OpenAPI contract. */
  private Description contract(String from, String to) throws IOException {
    Path folder = Files.createDirectories(directory.resolve("other"));
    String openapi = Files.readString(EXAMPLES.resolve("desk/openapi.yaml"));
    assertTrue(openapi.contains(from));
    Files.writeString(folder.resolve("openapi.yaml"), openapi.replace(from, to).replace("../library/", EXAMPLES.resolve("library") + "/"));
    return Weaver.describe(Files.writeString(folder.resolve("weave.yaml"), Files.readString(CONTRACT)
        .replace("../desk/openapi.yaml", "openapi.yaml").replace("../desk/asyncapi.yaml", EXAMPLES.resolve("desk/asyncapi.yaml").toString())));
  }

  @Test
  void theFieldsAreComparedToo() throws IOException {
    Description desk = Weaver.describe(EXAMPLES.resolve("desk/weave.yaml"));
    String status = "status: { type: string, readOnly: true, enum: [waiting, collected, returned], default: waiting }";

    // The contract promises a field the desk does not have.
    java.util.List<String> breaks = desk.breaks(contract(status, status + "\n        shelf: { type: string }"));
    assertTrue(breaks.contains("the contract has 'shelf' in GET /pickups/{id}, and this application does not"), breaks.toString());

    // The same field in another type.
    Description text = contract(status, status + "\n        shelf: { type: string }");
    breaks = contract(status, status + "\n        shelf: { type: integer }").breaks(text);
    assertTrue(breaks.contains("'shelf' in GET /pickups is string in the contract and integer in this application"), breaks.toString());

    // A contract that promises less is kept: the desk may give more.
    assertEquals(java.util.List.of(), contract(status, status + "\n        shelf: { type: string }").breaks(desk));
  }

  @Test
  void aMessageMustCarryWhatTheReceiverRequires() throws IOException {
    // The desk requires the days of a loan, and this contract's message on loan.approved carries the id only.
    Path folder = Files.createDirectories(directory.resolve("thin"));
    Files.writeString(folder.resolve("asyncapi.yaml"), """
        asyncapi: 3.0.0
        info: { title: Thin, version: 1.0.0 }
        channels:
          loanApproved:
            address: loan.approved
            messages:
              loanApproved: { payload: { type: object, required: [id], properties: { id: { type: string } } } }
          bookReturnedAtDesk: { $ref: "%s#/channels/bookReturnedAtDesk" }
        operations:
          receiveLoanApproved: { action: receive, channel: { $ref: "#/channels/loanApproved" } }
          sendBookReturned: { action: send, channel: { $ref: "#/channels/bookReturnedAtDesk" } }
        """.formatted(EXAMPLES.resolve("library/asyncapi.yaml")));
    Description thin = Weaver.describe(Files.writeString(folder.resolve("weave.yaml"), Files.readString(CONTRACT)
        .replace("../desk/openapi.yaml", EXAMPLES.resolve("desk/openapi.yaml").toString()).replace("../desk/asyncapi.yaml", "asyncapi.yaml")));
    java.util.List<String> breaks = Weaver.describe(EXAMPLES.resolve("desk/weave.yaml")).breaks(thin);
    assertTrue(breaks.contains("this application requires 'days' in the message loan.approved, and the contract does not carry it"), breaks.toString());
  }

  @Test
  void aContractThatIsNotThereIsAMistake() throws IOException {
    assertTrue(problem(desk("../pickup-point/weave.yaml", "../pickup-pint/weave.yaml")).contains("implements: there is no weave file at"));
  }
}
