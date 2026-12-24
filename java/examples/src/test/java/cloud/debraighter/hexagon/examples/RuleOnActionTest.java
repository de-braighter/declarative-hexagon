package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/** A rule before an action sees the stored item and what the caller gives, once the state allows the action. */
class RuleOnActionTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Claims, version: 1.0.0 }
      paths:
        /claims:
          post:
            requestBody: { $ref: "#/components/requestBodies/Claim" }
            responses: { "201": { $ref: "#/components/responses/Claim" } }
        /claims/{id}:
          parameters: [ { $ref: "#/components/parameters/id" } ]
          get:
            responses:
              "200":
                description: OK
                headers: { ETag: { schema: { type: string } } }
                content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } }
          put:
            parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
            requestBody: { $ref: "#/components/requestBodies/Claim" }
            responses: { "200": { $ref: "#/components/responses/Claim" } }
        /claims/{id}/decline:
          parameters: [ { $ref: "#/components/parameters/id" } ]
          post:
            parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
            requestBody:
              required: true
              content:
                application/json:
                  schema:
                    type: object
                    required: [reason]
                    properties: { reason: { type: string, minLength: 5 }, aside: { type: string } }
            responses: { "200": { $ref: "#/components/responses/Claim" } }
        /claims/{id}/pay:
          parameters: [ { $ref: "#/components/parameters/id" } ]
          post:
            parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
            requestBody:
              content: { application/json: { schema: { type: object, required: [slip], properties: { slip: { type: string } } } } }
            responses: { "200": { $ref: "#/components/responses/Claim" } }
      components:
        parameters:
          id: { name: id, in: path, required: true, schema: { type: string } }
          ifMatch: { name: If-Match, in: header, required: true, schema: { type: string } }
        schemas:
          Claim:
            type: object
            required: [id, amount, status]
            properties:
              id: { type: string, readOnly: true }
              amount: { type: number }
              status: { type: string, readOnly: true, enum: [open, declined, paid], default: open }
              note: { type: string, readOnly: true }
              slip: { type: string, readOnly: true }
        requestBodies:
          Claim: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } }
        responses:
          Claim: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } }
      """;
  private static final String RULES = """
      wellFounded:
        inputs: { amount: number, reason: string }
        returns: boolean
        result: amount < 1000 or utf16Length(reason) >= 20
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      rules: rules.yaml
      resources:
        /claims:
          state: status
          actions:
            decline: { from: open, to: declined, set: { note: reason, slip: aside } }
            pay: { from: open, to: paid, set: { slip: slip } }
          hooks: { usecase.beforeDecline: wellFounded }
          ruleBindings:
            wellFounded:
              rule: wellFounded
              inputs: { amount: stored.amount, reason: input.reason }
              refusal: { property: reason, message: A claim of 1000 or more needs a reason of 20 characters }
              checks:
                - { stored: { amount: 1000 }, input: { reason: Too much }, allowed: false }
                - { stored: { amount: 999.99 }, input: { reason: Too much }, allowed: true, outputs: {} }
      """;
  private static final String LONG = "{\"reason\":\"The receipt is missing here\"}";

  @TempDir Path directory;

  private Path write(String contract, String weave) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), contract);
    Files.writeString(directory.resolve("rules.yaml"), RULES);
    return Files.writeString(directory.resolve("weave.yaml"), weave);
  }

  /** Who is wrong in several ways hears the first reason in the order: form, version, state, rule. */
  @ParameterizedTest
  @MethodSource("cloud.debraighter.hexagon.examples.LastingTest#databases")
  void theRuleIsTheLastToDecide(String kind) throws Exception {
    String address = kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
    try (Server server = Start.start(write(CONTRACT, WEAVE), 0, address, new InMemoryBroker())) {
      Http http = new Http(server.uri());
      String path = "/claims/" + http.send("POST", "/claims", "{\"amount\":1000}").body().path("id").asText();
      String first = tag(http, path);
      assertEquals(400, http.send("POST", path + "/decline", "{\"reason\":\"no\"}", "If-Match", "\"old\"").status());
      assertEquals(428, http.send("POST", path + "/decline", "{\"reason\":\"Too much\"}").status());
      assertEquals(404, http.send("POST", "/claims/none/decline", "{\"reason\":\"Too much\"}", "If-Match", first).status());
      assertEquals(412, http.send("POST", path + "/decline", "{\"reason\":\"Too much\"}", "If-Match", "\"old\"").status());

      Http.Answer refused = http.send("POST", path + "/decline", "{\"reason\":\"Too much\"}", "If-Match", first);
      assertEquals(422, refused.status());
      assertEquals("A claim of 1000 or more needs a reason of 20 characters", refused.body().path("detail").asText());
      assertEquals("reason", refused.body().at("/errors/0/property").asText());
      assertEquals(first, tag(http, path), "nothing is written");

      Http.Answer declined = http.send("POST", path + "/decline", LONG, "If-Match", first);
      assertEquals(200, declined.status());
      assertEquals("The receipt is missing here", declined.body().path("note").asText());
      assertEquals(409, http.send("POST", path + "/decline", "{\"reason\":\"Too much\"}", "If-Match", tag(http, path)).status());

      String small = "/claims/" + http.send("POST", "/claims", "{\"amount\":999.99}").body().path("id").asText();
      assertEquals(200, http.send("POST", small + "/decline", "{\"reason\":\"Too much\"}", "If-Match", tag(http, small)).status());
    }
  }

  private static String tag(Http http, String path) throws Exception {
    return http.send("GET", path, "").headers().firstValue("ETag").orElseThrow();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '#', value = {
      "amount: stored.amount | amount: proposed.amount | source 'proposed.amount' does not exist before an action",
      "input.reason } | input.nothing } | source 'input.nothing': the action 'decline' takes no such input",
      "input.reason } | input.aside } | expected a required input of the action 'decline', got 'input.aside'",
      "input.reason } | stored.note } | expected a required readable non-null source, got 'stored.note'",
      "amount: stored.amount | amount: input.reason | source 'input.reason' is of the type string, the rule takes number",
      "refusal: | store: { note: $ }\\n        refusal: | a rule on an action only decides",
      "property: reason, message | property: reasons, message | refusal: 'reasons' is no input of the action",
      "beforeDecline: wellFounded | beforeCreate: wellFounded | source 'input.reason' exists before an action only",
      "beforeDecline: wellFounded | beforeDecline: wellFounded, usecase.beforePay: wellFounded | source 'input.reason': the action 'pay' takes no such input",
      "beforeDecline: wellFounded | beforeDecline: wellFounded, usecase.beforeCreate: wellFounded | stands before an action and before another write",
      "beforeDecline: wellFounded | afterDecline: wellFounded | rule binding 'wellFounded' does not fit usecase.afterDecline",
      "stored: { amount: 1000 }, input: | proposed: | example 1: expected 'input'",
      "allowed: false | allowed: true, outputs: {} | example 1: expected an approved proposal"})
  void aBindingThatDoesNotFitIsRefusedAtTheStart(String from, String to, String expected) throws Exception {
    assertTrue(WEAVE.contains(from), from);
    assertRefused(write(CONTRACT, WEAVE.replace(from, to.replace("\\n", "\n"))), expected);
  }

  @Test
  void whatNobodySendsOrFillsIsNoSource() throws Exception {
    assertRefused(write(CONTRACT.replace("reason: { type: string,", "reason: { readOnly: true, type: string,"), WEAVE),
        "expected a required input of the action 'decline', got 'input.reason'");
    assertRefused(write(CONTRACT.replace("[id, amount, status]", "[id, amount, status, slip]"), WEAVE.replace("input.reason }", "stored.slip }").replaceFirst("(?s)        checks:.*", "")),
        "nothing fills 'stored.slip' before rule binding 'wellFounded' reads it");
  }

  /** An action may have filled it on the way to the state in which the rule is asked. */
  @Test
  void whatAnEarlierActionFillsIsASource() throws Exception {
    String contract = CONTRACT.replace("[id, amount, status]", "[id, amount, status, slip]")
        .replace("            requestBody:\n              content:", "            requestBody:\n              required: true\n              content:")
        .replace("      requestBody:\n        content:", "      requestBody:\n        required: true\n        content:");
    String weave = WEAVE.replace("input.reason }", "stored.slip }").replaceFirst("(?s)        checks:.*", "").replace(", slip: aside }", " }")
        .replace("from: open, to: declined", "from: paid, to: declined");
    Path file = write(contract.replace(", aside: { type: string }", ""), weave);
    try (Server server = Start.start(file, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http http = new Http(server.uri());
      String path = "/claims/" + http.send("POST", "/claims", "{\"amount\":1}").body().path("id").asText();
      assertEquals(200, http.send("POST", path + "/pay", "{\"slip\":\"A1\"}", "If-Match", tag(http, path)).status());
      assertEquals(200, http.send("POST", path + "/decline", LONG, "If-Match", tag(http, path)).status());
    }
    String expected = "nothing fills 'stored.slip' before rule binding 'wellFounded' reads it";
    assertRefused(write(contract, weave.replace("from: paid, to: declined", "from: [paid, open], to: declined")), expected);
    assertRefused(write(contract.replace("slip: { type: string, readOnly: true }", "slip: { type: string, readOnly: true, default: none }"),
        WEAVE.replace("input.reason }", "stored.slip }").replaceFirst("(?s)        checks:.*", "")), expected);
  }

  @Test
  void aSentenceWithoutAVerdictIsRefused() throws Exception {
    String contract = CONTRACT.replace("[id, amount, status]", "[id, amount, status, slip]");
    String weave = WEAVE.substring(0, WEAVE.indexOf("    hooks:")) + """
            hooks: { usecase.beforeCreate: slip, usecase.beforeUpdate: slip }
            ruleBindings: { slip: { rule: slip, inputs: { amount: proposed.amount }, store: { slip: $ }, refusal: { message: Never } } }
        """;
    Path file = write(contract, weave);
    Files.writeString(directory.resolve("rules.yaml"), "slip: { inputs: { amount: number }, returns: string, result: \"'none'\" }");
    assertRefused(file, "refusal: the rule only stores and never says no");
  }

  @Test
  void anInputOfAnOptionalBodyMayBeMissing() throws Exception {
    String weave = WEAVE.replace("beforeDecline", "beforePay").replace("input.reason", "input.slip").replace("property: reason", "property: slip")
        .replaceFirst("(?s)        checks:.*", "");
    assertRefused(write(CONTRACT, weave), "expected a required input of the action 'pay', got 'input.slip'");
  }

  /** An input that only the rule reads is used. One that nobody reads is still a mistake. */
  @Test
  void aRuleThatReadsAnInputUsesIt() throws Exception {
    String weave = WEAVE.replace("set: { note: reason, slip: aside }", "set: { note: aside }");
    Weaver.check(write(CONTRACT, weave), Start.registry("used", new InMemoryBroker()));
    assertRefused(write(CONTRACT, WEAVE.replace(", slip: aside", "")), "nothing uses the input 'aside'");
  }

  /** Use cases that know nothing of rules would let everything pass. */
  @Test
  void useCasesThatAskNoRuleAreRefused() throws Exception {
    Registry registry = Start.registry("own", new InMemoryBroker());
    registry.actions((Resource resource, Part driven) -> new OwnUseCases(resource));
    Path weave = write(CONTRACT, WEAVE);
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.application(weave, registry)).getMessage();
    assertTrue(message.contains("the use cases for actions in the registry do not ask rules"), message);
  }

  private static final class OwnUseCases extends Part {
    OwnUseCases(Resource resource) {
      super(resource, cloud.debraighter.hexagon.Hook.Layer.USECASE);
    }

    @Override
    protected void act(cloud.debraighter.hexagon.Call<String, ObjectNode> call) {}
  }

  @Test
  void theSentenceOfARuleAlsoStandsBeforeACreation() throws Exception {
    String weave = WEAVE.replace("beforeDecline", "beforeCreate").replaceFirst("(?s)inputs: \\{ amount.*", """
        inputs: { amount: proposed.amount, reason: context.reason }
                refusal: { message: There is a reason missing }
        """) + "context: { reason: none }\n";
    try (Server server = Start.start(write(CONTRACT, weave), 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      Http.Answer refused = new Http(server.uri()).send("POST", "/claims", "{\"amount\":1000}");
      assertEquals(422, refused.status());
      assertEquals("There is a reason missing", refused.body().path("detail").asText());
      assertTrue(refused.body().path("errors").isEmpty(), "it is about no single property");
    }
  }

  private static void assertRefused(Path weave, String expected) {
    String message = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, Start.registry("wrong", new InMemoryBroker()))).getMessage();
    assertTrue(message.contains(expected), message);
  }
}
