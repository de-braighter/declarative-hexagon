package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.RuleExampleData.FIXTURES;
import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleOutput;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A rule that counts days and stores a date, on the SQL store. The readable code knows no dates. */
class DateRuleTest {
  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim"})
  void aRuleCountsTheDaysAndStoresADate(String mode) throws Exception {
    Path fixture = FIXTURES.resolveSibling("http").resolve("fixtures/dates");
    for (String file : new String[] {"weave.yaml", "rules.yaml", "openapi.yaml"}) {
      Files.copy(fixture.resolve(file), directory.resolve(file));
    }
    String database = "jdbc:h2:mem:dates-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    try (var app = RenewalApplication.start(mode, directory.resolve("weave.yaml"), database, directory.resolve("target"))) {
      var made = app.http().send("POST", "/hires", hire("2028-02-26", "2028-03-02"));
      assertEquals(201, made.status(), () -> made.body().toString());
      var hire = made.body();
      assertEquals(6, hire.required("days").asInt());
      assertEquals("2028-04-01", hire.required("due").asText());
      assertEquals(422, app.http().send("POST", "/hires", hire("2028-03-02", "2028-03-01")).status());
    }
  }

  @Test
  void aStoredDateIsADate() {
    var date = new RuleOutput("$", Kernel.Type.scalar(Kernel.Kind.STRING), true);
    assertEquals("2028-02-29", date.convert("2028-02-29"));
    assertThrows(IllegalArgumentException.class, () -> date.convert("2027-02-29"));
  }

  private static ObjectNode hire(String first, String last) {
    return JSON.createObjectNode().put("first", first).put("last", last).put("price", 100);
  }
}
