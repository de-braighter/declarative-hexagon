package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The examples keep what their scenarios promise, and a scenario notices when an application does not. */
class ScenariosTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath();
  private static final Path TASKS = EXAMPLES.resolve("tasks/weave.yaml");
  private static final Path EXPENSES = EXAMPLES.resolve("expenses/weave.yaml");

  @TempDir Path directory;

  private static List<Scenarios.Result> run(Path scenarios, Path weave) throws IOException {
    return Scenarios.read(scenarios).run(weave, name -> Start.registry(name, new InMemoryBroker()));
  }

  /** The failure of the only scenario with these steps, or null. */
  private String failure(Path weave, String... steps) throws IOException {
    return run(file(steps), weave).getFirst().failure();
  }

  private Path file(String... steps) throws IOException {
    Files.writeString(directory.resolve("persons.yaml"),
        Files.readString(EXAMPLES.resolve("expenses/persons.yaml")) + "Pia: [STAFF]\n");
    return Files.writeString(directory.resolve("scenarios.yaml"),
        "persons: persons.yaml\nscenarios:\n  one:\n    - " + String.join("\n    - ", steps) + "\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "orders"})
  void anExampleKeepsItsPromises(String example) throws IOException {
    List<Scenarios.Result> results = run(EXAMPLES.resolve(example + "/scenarios.yaml"), EXAMPLES.resolve(example + "/weave.yaml"));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
    assertTrue(results.size() > 2);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/office"})
  void aPartKeepsItsPromises(String at) throws IOException {
    List<Scenarios.Result> results = Scenarios.read(Wrapped.scenarios(EXAMPLES.resolve("expenses"), at))
        .runParts(Wrapped.file(EXPENSES, at), name -> Start.registries(name, new InMemoryBroker()));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
    assertTrue(results.size() > 2);
  }

  /** An application with code of its own brings its registry. */
  @Test
  void theLibraryKeepsItsPromises() throws IOException {
    List<Scenarios.Result> results = Scenarios.read(EXAMPLES.resolve("library/scenarios.yaml"))
        .run(EXAMPLES.resolve("library/weave.yaml"), name -> Library.code(Start.registry(name, new InMemoryBroker())));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  @Test
  void whoActsOnWhatIsOutOfDateIsRefusedUntilTheyLookAgain() throws IOException {
    assertEquals(null, failure(TASKS,
        "{ as: Sam, do: create, at: /tasks, with: { title: First }, name: task }",
        "{ as: Lea, do: read, item: task }",
        "{ as: Sam, do: update, item: task, with: { title: Second } }",
        "{ as: Lea, do: finish, item: task, refused: 412 }",
        "{ as: Lea, do: read, item: task, then: { title: Second } }",
        "{ as: Lea, do: finish, item: task }",
        "{ as: Sam, do: delete, item: task, refused: 412 }"));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "{ as: Sam, do: list, at: /expenses, then: [] }                                | must list [], and lists [train]",
      "{ as: Sam, do: read, item: train, then: { title: Bus, amount: 12.5 } }        | title must be \"Bus\", and is \"Train\"",
      "{ as: Sam, do: read, item: train, then: { status: null } }                    | status must be null, and is \"open\"",
      "{ as: Lea, do: approve, item: train, refused: 409 }                           | must be refused with 409, and was done",
      "{ as: Kim, do: pay, item: train }                                             | refused with 409",
      "{ as: Kim, do: pay, item: train, refused: 422 }                               | must be refused with 422, and was with 409",
      "{ as: Sam, do: update, item: train, with: { amount: 0 }, refused: { status: 400, property: title } } | the refusal must be about title"
  })
  void aBrokenPromiseIsNamed(String row) throws IOException {
    String[] parts = row.split(" \\| ");
    String failure = failure(EXPENSES, "{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }",
        parts[0].strip());
    assertTrue(failure.startsWith("step 2 (") && failure.contains(parts[1].strip()), failure);
  }

  @Test
  void aSortedListHasAnOrder() throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), Files.readString(EXAMPLES.resolve("tasks/openapi.yaml")).replace(
        "get: { responses: { \"200\": { $ref: \"#/components/responses/Tasks\" }",
        "get: { parameters: [ { name: sort, in: query, schema: { type: string, enum: [title, -title] } } ],"
            + " responses: { \"200\": { $ref: \"#/components/responses/Tasks\" }"));
    Path weave = Files.copy(TASKS, directory.resolve("weave.yaml"));
    String failure = failure(weave,
        "{ do: create, at: /tasks, with: { title: B }, name: b }",
        "{ do: create, at: /tasks, with: { title: A }, name: a }",
        "{ do: list, at: /tasks, with: { sort: title }, then: [a, b] }",
        "{ do: list, at: /tasks, then: [b, a] }",
        "{ do: list, at: /tasks, with: { sort: -title }, then: [a, b] }");
    assertTrue(failure.startsWith("step 5 (") && failure.contains("must list [a, b], and lists [b, a]"), failure);
  }

  /** A list may come in pages, and an item on the second one is an item too. */
  @Test
  void aListIsReadToItsEnd() throws IOException {
    Files.writeString(directory.resolve("openapi.yaml"), Files.readString(EXAMPLES.resolve("tasks/openapi.yaml")).replace(
        "get: { responses: { \"200\": { $ref: \"#/components/responses/Tasks\" }",
        "get: { parameters: [ { name: limit, in: query, schema: { type: integer, minimum: 1, maximum: 9, default: 1 } },"
            + " { name: offset, in: query, schema: { type: integer, minimum: 0, default: 0 } } ],"
            + " responses: { \"200\": { $ref: \"#/components/responses/Tasks\" }"));
    Path weave = Files.copy(TASKS, directory.resolve("weave.yaml"));
    String[] steps = {"{ do: create, at: /tasks, with: { title: A }, name: a }", "{ do: create, at: /tasks, with: { title: B }, name: b }",
        "{ do: list, at: /tasks, then: [a, b] }", "{ do: list, at: /tasks, with: { limit: 1, offset: 1 } }", "{ do: list, at: /tasks, then: [a] }"};
    String failure = failure(weave, steps);
    assertTrue(failure.startsWith("step 5 (") && failure.contains("must list [a], and lists [a, b]"), failure);
  }

  /** The form still holds the title, so what is wrong is that the item is gone. */
  @Test
  void whoHasSeenAnItemRemembersItWhenItIsGone() throws IOException {
    assertEquals(null, failure(EXPENSES,
        "{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }",
        "{ as: Sam, do: delete, item: train }",
        "{ as: Sam, do: update, item: train, with: { amount: 13 }, refused: 404 }"));
  }

  @Test
  void whatIsGoneIsGoneAlsoForWhoHasNeverSeenIt() throws IOException {
    String[] steps = {"{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }",
        "{ as: Sam, do: delete, item: train }", "{ as: Pia, do: update, item: train, with: { amount: 13 }, refused: 404 }"};
    assertEquals(null, failure(EXPENSES, steps));
    steps[2] = steps[2].replace("404", "400");
    assertTrue(failure(EXPENSES, steps).contains("was with 404"));
  }

  /** As on a page: whoever leaves a form empty still sends it, and the contract decides. */
  @Test
  void anActionWithoutInputSendsAnEmptyForm() throws IOException {
    String contract = Files.readString(EXAMPLES.resolve("tasks/openapi.yaml"))
        .replace("title: { type: string, minLength: 1, maxLength: 200 }", "title: { type: string, minLength: 1, maxLength: 200 }\n        note: { type: string, readOnly: true }");
    String finish = "  /tasks/{id}/finish:\n    parameters: [ { $ref: \"#/components/parameters/id\" } ]\n    post:\n";
    assertTrue(contract.contains(finish));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(finish, finish
        + "      requestBody: { required: true, content: { application/json: { schema: { type: object, properties: { note: { type: string } } } } } }\n"));
    Path weave = Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(TASKS).replace("to: done }", "to: done, set: { note: note } }"));
    assertEquals(null, failure(weave, "{ do: create, at: /tasks, with: { title: A }, name: a }", "{ do: finish, item: a, then: { note: null } }",
        "{ do: create, at: /tasks, with: { title: B }, name: b }", "{ do: finish, item: b, with: { note: Well done }, then: { note: Well done } }"));
  }

  @Test
  void namesThatNobodyKnowsAreFoundBeforeTheFirstStep() throws IOException {
    String message = assertThrows(IllegalArgumentException.class, () -> failure(EXPENSES,
        "{ as: Max, do: create, at: /expenses, with: { titel: Train }, name: train }",
        "{ as: Sam, do: refund, item: train }",
        "{ as: Sam, do: read, item: hotel }",
        "{ as: Sam, do: read, item: train, then: { state: open } }",
        "{ as: Sam, do: list, at: /costs }",
        "{ as: Sam, do: list, item: train }",
        "{ as: Sam, do: create, at: /expenses, name: train }",
        "{ as: Sam, do: delete, item: train, then: { title: Train } }")).getMessage();
    for (String part : List.of("step 1: there is no person Max", "step 1: create takes no titel",
        "step 2: the contract offers no refund at /expenses", "step 3: no step before names an item hotel", "step 4: an item has no state",
        "step 5: the contract has no resource /costs", "step 6: list needs the path of a resource in 'at'",
        "step 7: there is an item train already", "step 8: a deletion answers nothing")) {
      assertTrue(message.contains(part), () -> part + " is missing in: " + message);
    }
  }

  /** Otherwise a scenario would praise the application for refusing what nobody can do. */
  @Test
  void whatIsRefusedToOneIsDoneByAnother() throws IOException {
    String message = assertThrows(IllegalArgumentException.class, () -> failure(EXPENSES,
        "{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 1 }, name: train }",
        "{ as: Sam, do: approve, item: train, refused: 403 }")).getMessage();
    assertTrue(message.contains("no scenario has a person who may do this"), message);
  }

  @Test
  void aWrongFormIsReported() throws IOException {
    Path file = file("{ as: Sam, do: list, at: /expenses, refused: 200 }", "{ as: Sam, at: /expenses }");
    String message = assertThrows(IllegalArgumentException.class, () -> Scenarios.read(file)).getMessage();
    assertTrue(message.contains("minimum value of 400") && message.contains("required property 'do'"), message);
  }
}
