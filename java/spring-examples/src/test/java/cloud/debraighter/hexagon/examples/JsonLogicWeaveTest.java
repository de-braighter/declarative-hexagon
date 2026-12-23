package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.generator.Generator;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static cloud.debraighter.hexagon.examples.RuleExampleData.RENEWAL;
import static org.junit.jupiter.api.Assertions.*;

class JsonLogicWeaveTest {
  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void explicitProviderSuppliesTheManualReviewFact(String mode) throws Exception {
    Path weave = fixture(false);
    String database = "jdbc:h2:mem:manual-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    try (var app = RenewalApplication.start(mode, weave, database, directory.resolve("manualapp"), true)) {
      Http http = app.http();
      var created = expect(http, "POST", "/contracts", "Support", 60, 201);
      String path = "/contracts/" + created.required("id").asText();
      // The underlying quote is Accept; the explicit MAN- predicate makes it Review.
      expect(http, "PUT", path, "MAN-42", 48, 422);
      assertEquals(created, http.send("GET", path, "").body());
      // A store hook must not change the proposed title used by the external provider.
      expect(http, "PUT", path, "Support", 48, 409);
      assertEquals(created, http.send("GET", path, "").body());
      var approved = expect(http, "PUT", path, "Normalized", 48, 200);
      assertEquals("Accept", approved.required("decision").asText());
      assertEquals(9000, approved.required("agreedNetCents").asInt());
      expect(http, "PUT", path, "MAN-42", 48, 422);
      assertEquals(approved, http.send("GET", path, "").body());
    }
  }

  @Test
  void malformedProviderFailsBeforeServingOrGeneration() throws Exception {
    Path weave = fixture(true);
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(weave,
        RenewalApplication.registry("jdbc:h2:mem:invalid-jsonlogic")));
    assertTrue(error.getMessage().contains("JsonLogic"), error::getMessage);
    for (boolean slim : List.of(true, false)) {
      assertThrows(IllegalArgumentException.class, () -> Generator.generate(slim, weave,
          "org.example.invalid", directory.resolve(slim ? "slim" : "readable")));
    }
  }

  private Path fixture(boolean invalid) throws Exception {
    for (String name : List.of("openapi.yaml", "rules.yaml", "compositions.yaml", "manual.json")) {
      Files.copy(RENEWAL.resolve(name), directory.resolve(name));
    }
    if (invalid) Files.writeString(directory.resolve("manual.json"), "{\"unknown\": []}");
    String source = Files.readString(RENEWAL.resolve("weave.yaml"))
        .replace("    hooks:\n", "    hooks:\n      driven.beforeUpdate: normalizeProposal\n")
        .replace("composition: protectedRenewal", "composition: manualRenewal")
        .replace("previousCapCents: stored.priceCapCents", """
            previousCapCents: stored.priceCapCents
                      manual:
                        jsonLogic: manual.json
                        inputs: {code: proposed.title}""")
        .replace("decision: assessment.instructions.decision", "decision: decision");
    return Files.writeString(directory.resolve("weave.yaml"), source);
  }

  private static JsonNode expect(Http http, String method, String path, String title, int months, int status) throws Exception {
    var proposal = JSON.createObjectNode().put("title", title).put("months", months)
        .put("score", 70).put("overdueDays", 30).put("years", 5)
        .put("listCents", 10000).put("costCents", 7500).put("signed", true);
    var response = http.send(method, path, proposal);
    assertEquals(status, response.status(), () -> method + " " + path + ": " + response.body());
    return response.body();
  }
}
