package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A check reports every mistake and touches neither the store nor the broker. */
class CheckTest {
  private static final Path EXAMPLES = Path.of("../../example").toAbsolutePath();

  @TempDir Path directory;

  /** Fails as soon as anybody uses it. */
  private static <T> T untouched(Class<T> type) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
        (proxy, method, arguments) -> fail("the check used " + type.getSimpleName() + "." + method.getName())));
  }

  private static Registry registry() {
    return new Registry(RestDelegate.aspect(), MessageDelegate.aspect(untouched(Broker.class)), CrudDelegate.aspect(),
        ApprovalDelegate.aspect(), SqlStoreDelegate.aspect(untouched(DataSource.class)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"desk", "tasks", "expenses", "masterdata/catalog", "masterdata/billing", "masterdata/sales", "masterdata/warehouse"})
  void aCorrectApplicationPasses(String example) {
    assertDoesNotThrow(() -> Weaver.check(EXAMPLES.resolve(example + "/weave.yaml"), registry()));
  }

  @Test
  void allMistakesAreReportedTogether() throws IOException {
    Path library = EXAMPLES.resolve("library");
    Files.copy(library.resolve("asyncapi.yaml"), directory.resolve("asyncapi.yaml"));
    String contract = Files.readString(library.resolve("openapi.yaml"));
    String days = "        days: {";
    assertTrue(contract.contains(days));
    Files.writeString(directory.resolve("openapi.yaml"),
        contract.replace(days, "        tags: { type: array, items: { type: string } }\n" + days));
    String weave = Files.readString(library.resolve("weave.yaml"));
    assertTrue(weave.contains("to: returned"));
    Path file = Files.writeString(directory.resolve("weave.yaml"), weave.replace("to: returned", "to: gone"));

    List<String> found = assertThrows(IllegalArgumentException.class, () -> Weaver.check(file, registry()))
        .getMessage().lines().filter(line -> line.startsWith("- ")).toList();

    assertEquals(3, found.size(), () -> String.join("\n", found));
    assertTrue(found.stream().anyMatch(line -> line.contains("names the state 'gone'")));
    assertTrue(found.stream().anyMatch(line -> line.contains("hook 'atMostFourWeeks' is not registered")));
    assertTrue(found.stream().anyMatch(line -> line.contains("property 'tags' is not a string")));
  }

  /** An application that is only a guest in its database leaves the tables to their owner. */
  @Test
  void aGuestRunsNoMigrations() throws IOException {
    Files.copy(EXAMPLES.resolve("tasks/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.writeString(directory.resolve("migrations.yaml"), "one: { drop: [notes] }");
    Path file = Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(EXAMPLES.resolve("tasks/weave.yaml")) + "\nmigrations: migrations.yaml\n");
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(file, registry())).getMessage();
    assertTrue(message.contains("somebody else has to change the tables"), message);
  }

  @Test
  void nothingIsBuiltWhenAnotherResourceHasAMistake() {
    // The library misses its hook at /loans, so not even the table for /books may be created.
    String message = assertThrows(IllegalArgumentException.class,
        () -> Weaver.weave(EXAMPLES.resolve("library/weave.yaml"), registry())).getMessage();
    assertTrue(message.contains("atMostFourWeeks"));
  }
}
