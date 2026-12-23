package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.rules.RuleOutput;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.*;

/** Managed scalar values cross the same exact boundary in the runtime and generated app. */
class RuleOutputTest {
  @TempDir Path directory;

  @Test
  void storageRejectsRoundingAndOverflow() {
    var integer = new RuleOutput("$", Kernel.Type.scalar(Kernel.Kind.INTEGER));
    var decimal = new RuleOutput("$", Kernel.Type.scalar(Kernel.Kind.NUMBER));
    assertEquals(Long.MAX_VALUE, integer.convert(Kernel.number(Long.toString(Long.MAX_VALUE))));
    assertThrows(IllegalArgumentException.class, () -> integer.convert(Kernel.number("9223372036854775808")));
    assertEquals(new BigDecimal("0.125"), decimal.convert(Kernel.apply("/", Kernel.number("1"), Kernel.number("8"))));
    assertThrows(IllegalArgumentException.class, () -> decimal.convert(Kernel.apply("/", Kernel.number("1"), Kernel.number("3"))));
    assertThrows(IllegalArgumentException.class, () -> decimal.convert(Kernel.number("1".repeat(100_001))));
    var enumeration = new RuleOutput("$", RuleCompiler.outputType(Map.of("type", "string", "enum", List.of("V1", "V3"))));
    assertEquals("V1", enumeration.convert("V1"));
    assertThrows(IllegalArgumentException.class, () -> enumeration.convert("V4"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void managedValuesSurviveUnboundUpdatesAndActions(String mode) throws Exception {
    Path weave = ManagedOutputRuntimeTest.fixture(directory, false);
    Files.writeString(weave, Files.readString(weave)
        .replace("    driving: own\n", "")
        .replace("      driven.beforeCreate: mutate\n", "")
        .replace("      driven.beforeUpdate: mutate\n", "      usecase.beforeUpdate: replaceManaged\n"));
    var hook = new RenewalApplication.TestHook(
        registry -> registry.hook("replaceManaged", ObjectNode.class, ObjectNode.class, call ->
            call.input().put("id", "ignored").put("total", 123).put("title", "Normalized")),
        """
        package %s.items;
        @org.springframework.stereotype.Component
        final class Mutation implements ReplaceManaged {
          public Item apply(Item item) {
            return new Item("ignored", item.amount(), "Normalized", item.status(), 123L, item.note());
          }
        }
        """);
    String database = "jdbc:h2:mem:managedaction-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    try (var app = RenewalApplication.start(mode, weave, database, directory.resolve("actionapp"), hook)) {
      Http http = app.http();
      var created = http.send("POST", "/items", "{\"amount\":5,\"title\":\"First\",\"total\":999}");
      assertEquals(201, created.status());
      String id = created.body().required("id").asText();
      assertEquals(10, created.body().required("total").asInt());
      String path = "/items/" + id;
      var updated = http.send("PUT", path, "{\"amount\":7,\"title\":\"Second\",\"total\":999}");
      assertEquals(200, updated.status());
      assertEquals(id, updated.body().required("id").asText());
      assertEquals(10, updated.body().required("total").asInt());
      assertEquals("Normalized", updated.body().required("title").asText());
      var approved = http.send("POST", path + "/approve", "");
      assertEquals(200, approved.status());
      assertEquals("approved", approved.body().required("status").asText());
      assertEquals(10, approved.body().required("total").asInt());
      assertEquals(approved.body(), http.send("GET", path, "").body());
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void scalarOutputWithoutVerdictMustFitItsStorageContract(String mode) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: {title: Amount, version: "1"}
        paths:
          /contracts:
            post:
              requestBody: {$ref: "#/components/requestBodies/Contract"}
              responses: {"201": {$ref: "#/components/responses/Contract"}}
          /contracts/{id}:
            parameters: [{name: id, in: path, required: true, schema: {type: string}}]
            get:
              responses: {"200": {$ref: "#/components/responses/Contract"}}
            put:
              requestBody: {$ref: "#/components/requestBodies/Contract"}
              responses: {"200": {$ref: "#/components/responses/Contract"}}
        components:
          requestBodies:
            Contract:
              required: true
              content: {application/json: {schema: {$ref: "#/components/schemas/Contract"}}}
          responses:
            Contract:
              description: Stored amount
              content: {application/json: {schema: {$ref: "#/components/schemas/Contract"}}}
          schemas:
            Contract:
              type: object
              additionalProperties: false
              required: [id, units, divisor, amount]
              properties:
                id: {type: string, readOnly: true}
                units: {type: integer}
                divisor: {type: integer, minimum: 1}
                amount: {type: number, minimum: 0, readOnly: true}
        """);
    Files.writeString(directory.resolve("rules.yaml"), """
        amount:
          inputs: {units: integer, divisor: integer}
          returns: number
          result: units / divisor
        """);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), """
        openapi: openapi.yaml
        rules: rules.yaml
        resources:
          /contracts:
            hooks: {usecase.beforeCreate: calculate, usecase.beforeUpdate: calculate}
            ruleBindings:
              calculate:
                rule: amount
                inputs: {units: proposed.units, divisor: proposed.divisor}
                store: {amount: "$"}
        """);
    String database = "jdbc:h2:mem:amount-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    try (var app = RenewalApplication.start(mode, weave, database, directory.resolve("amountapp"))) {
      Http http = app.http();
      var created = http.send("POST", "/contracts", JSON.createObjectNode()
          .put("units", 1).put("divisor", 8).put("amount", 99));
      assertEquals(201, created.status());
      assertEquals(0, new BigDecimal("0.125").compareTo(created.body().required("amount").decimalValue()));
      String path = "/contracts/" + created.body().required("id").asText();
      var original = http.send("GET", path, "").body();
      assertEquals(500, http.send("PUT", path, "{\"units\":1,\"divisor\":3}").status());
      assertEquals(original, http.send("GET", path, "").body());
      assertEquals(500, http.send("PUT", path, "{\"units\":-1,\"divisor\":8}").status());
      assertEquals(original, http.send("GET", path, "").body());
      assertEquals(500, http.send("POST", "/contracts", "{\"units\":1,\"divisor\":3}").status());
      try (var connection = DriverManager.getConnection(database, "sa", "");
           var statement = connection.createStatement();
           var rows = statement.executeQuery("select count(*) from \"contracts\"")) {
        assertTrue(rows.next());
        assertEquals(1, rows.getInt(1));
      }
      assertEquals(200, http.send("PUT", path, "{\"units\":2,\"divisor\":5}").status());
      assertEquals(0, new BigDecimal("0.4").compareTo(http.send("GET", path, "").body().required("amount").decimalValue()));
    }
  }
}
