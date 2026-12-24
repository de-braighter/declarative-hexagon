package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;

/** A rule may read a list of the item, so what follows from the lines is kept with them. */
class ComputedTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Offers, version: 1.0.0 }
      paths:
        /offers:
          post:
            requestBody: { $ref: "#/components/requestBodies/Offer" }
            responses: { "201": { $ref: "#/components/responses/Offer" } }
        /offers/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { $ref: "#/components/responses/Offer" } } }
          put:
            requestBody: { $ref: "#/components/requestBodies/Offer" }
            responses: { "200": { $ref: "#/components/responses/Offer" } }
      components:
        schemas:
          Offer:
            type: object
            required: [id, name, lines, total]
            properties:
              id: { type: string, readOnly: true }
              name: { type: string }
              lines: { type: array, minItems: 1, items: { $ref: "#/components/schemas/Line" } }
              gifts: { type: array, items: { $ref: "#/components/schemas/Line" } }
              total: { type: number, readOnly: true }
              copy: { type: array, readOnly: true, items: { $ref: "#/components/schemas/Line" } }
          Line:
            type: object
            required: [quantity, unitPrice]
            additionalProperties: false
            properties:
              quantity: { type: integer, minimum: 1 }
              unitPrice: { type: number, minimum: 0 }
              note: { type: [string, "null"] }
          Lines: { type: array, items: { $ref: "#/components/schemas/Line" } }
        requestBodies:
          Offer: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Offer" } } } }
        responses:
          Offer: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Offer" } } } }
      """;
  private static final String RULES = """
      total:
        inputs: { lines: "openapi#/components/schemas/Lines" }
        returns: number
        fold: lines
        seed: 0
        step: acc + item.quantity * item.unitPrice
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      rules: rules.yaml
      resources:
        /offers:
          hooks: { usecase.beforeCreate: total, usecase.beforeUpdate: total }
          ruleBindings:
            total:
              rule: total
              inputs: { lines: proposed.lines }
              store: { total: $ }
              checks:
                - { proposed: { lines: [ { quantity: 3, unitPrice: 0.1 }, { quantity: 1, unitPrice: 0.2, note: null } ] }, allowed: true, outputs: { total: 0.5 } }
      """;

  @TempDir Path directory;

  private Path write(String contract, String rules, String weave) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    Files.writeString(directory.resolve("rules.yaml"), rules);
    return Files.writeString(directory.resolve("weave.yaml"), weave);
  }

  @ParameterizedTest
  @MethodSource("cloud.debraighter.hexagon.examples.LastingTest#databases")
  void theTotalFollowsFromTheLines(String kind) throws Exception {
    String address = kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
    String path;
    try (Server server = Start.start(write(CONTRACT, RULES, WEAVE), 0, address, new InMemoryBroker())) {
      Http http = new Http(server.uri());
      JsonNode made = http.send("POST", "/offers", offer("[{\"quantity\":3,\"unitPrice\":0.1},{\"quantity\":1,\"unitPrice\":0.2},{\"quantity\":7,\"unitPrice\":19.95}]")).body();
      total("140.15", made);
      path = "/offers/" + made.path("id").asText();
      total("140.65", http.send("PUT", path, offer("[{\"quantity\":10,\"unitPrice\":0.1,\"note\":null},{\"quantity\":7,\"unitPrice\":19.95}]")).body());
    }
    try (Server server = Start.start(directory.resolve("weave.yaml"), 0, address, new InMemoryBroker())) {
      total("140.65", new Http(server.uri()).send("GET", path, "").body());
    }
  }

  /** The total of a client has no effect. */
  private static String offer(String lines) {
    return "{\"name\":\"A\",\"total\":1,\"lines\":" + lines + "}";
  }

  private static void total(String expected, JsonNode offer) {
    assertEquals(0, new BigDecimal(expected).compareTo(offer.path("total").decimalValue()), offer::toString);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '#', value = {
      "proposed.lines } | proposed.name } | source 'proposed.name' is of the type string, the rule takes array",
      "proposed.lines } | proposed.gifts } | expected a required writable non-null source, got 'proposed.gifts'",
      "proposed.lines } | stored.lines } | stored inputs require usecase.beforeUpdate",
      "store: { total: $ } | store: { copy: $ } | output property 'copy'",
      "[quantity, unitPrice] | [quantity] | source 'proposed.lines' does not require /*/unitPrice, which the rule needs",
      "quantity: { type: integer, minimum: 1 } | quantity: { type: number, minimum: 1 } | source 'proposed.lines' is of the type number at /*/quantity, the rule takes integer",
      "unitPrice: { type: number, minimum: 0 } | unitPrice: { type: number } | source 'proposed.lines' allows values outside the rule input contract at /*/unitPrice",
      "additionalProperties: false | additionalProperties: true | source 'proposed.lines' allows fields at /* that the rule does not know",
      "unitPrice: { type: number, minimum: 0 } | unitPrice: { type: number, minimum: 0 }, more: { type: string } | has the field /*/more, which the rule does not know",
      "unitPrice: { type: number, minimum: 0 } | unitPrice: { type: [number, \"null\"], minimum: 0 } | source 'proposed.lines' may be null at /*/unitPrice, which the rule does not take",
      "quantity: { type: integer, minimum: 1 } | quantity: { type: [integer, string], minimum: 1 } | source 'proposed.lines' is of no single type at /*/quantity, the rule takes integer",
      "quantity: { type: integer, minimum: 1 } | quantity: { type: integer, exclusiveMinimum: -1 } | source 'proposed.lines' allows values outside the rule input contract at /*/quantity",
      "lines: { type: array, minItems: 1, | lines: { type: [array, \"null\"], minItems: 1, | source 'proposed.lines' may be null, and a rule takes no null"})
  void aBindingThatCouldFailLaterIsRefusedAtTheStart(String from, String to, String expected) throws Exception {
    // The rule keeps the lines as they are here, and the contract of the item changes beside it.
    String changed = CONTRACT.replace("Lines: { type: array, items: { $ref: \"#/components/schemas/Line\" } }",
        "Lines: { type: array, items: { $ref: \"#/components/schemas/Known\" } }");
    String line = CONTRACT.substring(CONTRACT.indexOf("    Line:\n"), CONTRACT.indexOf("    Lines:"));
    changed = changed.replace("    Lines:", line.replace("Line:", "Known:") + "    Lines:");
    String weave = WEAVE.replaceFirst("(?s)        checks:.*", "");
    assertTrue((CONTRACT + weave).contains(from), from);
    int at = changed.indexOf(from);
    if (at >= 0) changed = changed.substring(0, at) + to.replace(", more:", "\n        more:") + changed.substring(at + from.length());
    Path file = write(changed, RULES, weave.replace(from, to));
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(file, Start.registry("wrong", new InMemoryBroker()))).getMessage();
    assertTrue(message.contains("rule binding 'total'") && message.contains(expected), message);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{ type: integer, exclusiveMinimum: 0 }", "{ $ref: \"#/components/schemas/Whole\", minimum: 1 }",
      "{ $ref: \"#/components/schemas/Positive\", minimum: 0 }"})
  void aLimitInAnotherFormIsUnderstood(String quantity) throws Exception {
    String line = CONTRACT.substring(CONTRACT.indexOf("    Line:\n"), CONTRACT.indexOf("    Lines:"));
    String changed = CONTRACT.replace("Lines: { type: array, items: { $ref: \"#/components/schemas/Line\" } }",
            "Whole: { type: integer }\n    Positive: { type: integer, minimum: 1 }\n    Lines: { type: array, items: { $ref: \"#/components/schemas/Known\" } }")
        .replace(line, line.replace("{ type: integer, minimum: 1 }", quantity) + line.replace("Line:", "Known:"));
    Weaver.check(write(changed, RULES, WEAVE), Start.registry("right", new InMemoryBroker()));
  }

  @Test
  void aListIsNoNumber() throws Exception {
    Path file = write(CONTRACT, "total: { inputs: { lines: number }, result: lines }", WEAVE.replaceFirst("(?s)        checks:.*", ""));
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(file, Start.registry("wrong", new InMemoryBroker()))).getMessage();
    assertTrue(message.contains("rule binding 'total': source 'proposed.lines' is of the type array, the rule takes number"), message);
  }

  @Test
  void aCheckRunsTheRuleOnItsList() throws Exception {
    Path file = write(CONTRACT, RULES, WEAVE.replace("outputs: { total: 0.5 }", "outputs: { total: 0.4 }"));
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(file, Start.registry("example", new InMemoryBroker()))).getMessage();
    assertTrue(message.contains("example 1: unexpected example output 'total'"), message);
  }
}
