package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The duration rule is independent of the hooks that implement it. */
abstract class ShopSuite extends ContractSuite {
  private static final int LIMIT = Integer.getInteger("shop.test.limit", 60);
  @Override
  Path weave() {
    return Path.of("../../example/shop/weave.yaml");
  }

  private static String contract(int months) {
    return "{\"title\":\"Support\",\"months\":" + months + "}";
  }

  @Test
  void bothWritesAcceptTheDurationLimit() throws Exception {
    var created = http.send("POST", "/contracts", contract(LIMIT));
    assertEquals(201, created.status());
    String path = "/contracts/" + created.body().required("id").asText();
    assertEquals(LIMIT, http.send("GET", path, "").body().required("months").asInt());
    assertEquals(200, http.send("PUT", path, contract(12)).status());
    assertEquals(200, http.send("PUT", path, contract(LIMIT)).status());
    assertEquals(LIMIT, http.send("GET", path, "").body().required("months").asInt());
  }

  @Test
  void schemaRejectionLeavesContractsUnchanged() throws Exception {
    rejectedWritesLeaveContractsUnchanged(contract(0), 400);
  }

  @Test
  void integerOverflowLeavesContractsUnchanged() throws Exception {
    rejectedWritesLeaveContractsUnchanged("{\"title\":\"Support\",\"months\":9223372036854775808}", 400);
  }

  @Test
  void ruleRejectionLeavesContractsUnchanged() throws Exception {
    rejectedWritesLeaveContractsUnchanged(contract(LIMIT + 1), 422);
  }

  /** So that a message can stand at its field, whatever has refused the value. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "{\"title\":\"\",\"months\":0}               | 400 | months,title",
      "{\"title\":\"Support\"}                       | 400 | months",
      "{\"title\":\"Support\",\"months\":\"many\"}   | 400 | months",
      "{\"title\":\"Support\",\"months\":1,\"x\":1} | 400 | x",
      "{\"title\":\"Support\",\"months\":61}         | 422 | months"})
  void aProblemNamesItsProperties(String proposal, int status, String properties) throws Exception {
    var answer = http.send("POST", "/contracts", proposal);
    assertEquals(status, answer.status());
    List<String> named = new ArrayList<>();
    answer.body().required("errors").forEach(error -> {
      named.add(error.required("property").asText());
      assertFalse(error.required("message").asText().isBlank());
      assertFalse(error.required("message").asText().contains("/"), () -> "names a place: " + error);
    });
    assertEquals(List.of(properties.split(",")), named);
  }

  private String claim() throws Exception {
    return "/claims/" + http.send("POST", "/claims", "{\"text\":\"Broken\"}").body().required("id").asText();
  }

  @Test
  void whatAnActionTakesIsStored() throws Exception {
    String claim = claim();
    var declined = http.send("POST", claim + "/decline", "{\"reason\":\"Too late\"}");
    assertEquals(200, declined.status());
    assertEquals("Too late", declined.body().path("note").asText());
    assertEquals(declined.body(), http.send("GET", claim, "").body());
    // An action without an input leaves the property alone, one whose input is missing empties it.
    assertEquals("Too late", http.send("POST", claim + "/reopen", "").body().path("note").asText());
    var accepted = http.send("POST", claim + "/accept", "");
    assertEquals(200, accepted.status());
    assertFalse(accepted.body().hasNonNull("note"));
    assertFalse(http.send("GET", claim, "").body().hasNonNull("note"));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', nullValues = "none", value = {
      "decline | none                              | none",
      "decline | {}                                | reason",
      "decline | {\"reason\":\"No\"}               | reason",
      "decline | {\"reason\":\"Too late\",\"x\":1} | x",
      "decline | []                                | none",
      "accept  | {\"note\":1}                      | note",
      "accept  | {\"reason\":\"Fine\"}             | reason"})
  void whatAnActionTakesKeepsTheContract(String action, String body, String property) throws Exception {
    String claim = claim();
    var answer = http.send("POST", claim + "/" + action, body == null ? "" : body);
    assertEquals(400, answer.status());
    if (property != null) assertEquals(property, answer.body().at("/errors/0/property").asText());
    assertEquals("open", http.send("GET", claim, "").body().path("status").asText());
  }

  @Test
  void ofTwoActionsAtTheSameTimeOneIsRejected() throws Exception {
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 50; round++) {
        String claim = claim();
        var start = new CyclicBarrier(2);
        List<Future<Integer>> answers = new ArrayList<>();
        for (String action : List.of("accept", "decline")) {
          answers.add(pool.submit(() -> {
            start.await();
            return http.send("POST", claim + "/" + action, action.equals("accept") ? "" : "{\"reason\":\"Too late\"}").status();
          }));
        }
        assertEquals(609, answers.get(0).get() + answers.get(1).get(), "one 200 and one 409");
      }
    }
  }

  private void rejectedWritesLeaveContractsUnchanged(String proposal, int status) throws Exception {
    var created = http.send("POST", "/contracts", contract(LIMIT));
    assertEquals(201, created.status());
    String path = "/contracts/" + created.body().required("id").asText();
    JsonNode before = contracts();
    var post = http.send("POST", "/contracts", proposal);
    assertEquals(status, post.status());
    assertEquals(before, contracts());
    var put = http.send("PUT", path, proposal);
    assertEquals(status, put.status());
    assertEquals(created.body(), http.send("GET", path, "").body());

    JsonNode api = openapi();
    checkProblem(api, "/contracts", "post", post);
    checkProblem(api, "/contracts/{id}", "put", put);
  }

  private JsonNode contracts() throws Exception {
    var answer = http.send("GET", "/contracts", "");
    assertEquals(200, answer.status());
    assertTrue(answer.body().isArray());
    return answer.body();
  }

  private static void checkProblem(JsonNode api, String path, String method, Http.Answer answer) {
    String media = answer.headers().firstValue("Content-Type").orElseThrow().split(";")[0];
    assertEquals("application/problem+json", media);
    assertEquals(answer.status(), answer.body().required("status").intValue());
    assertFalse(answer.body().required("detail").asText().isBlank());

    JsonNode response = api.required("paths").required(path).required(method)
        .required("responses").required(Integer.toString(answer.status()));
    JsonNode schema = resolve(api, response).required("content").required(media).required("schema");
    var errors = JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(resolve(api, schema)).validate(answer.body());
    assertTrue(errors.isEmpty(), errors::toString);
  }

  private static JsonNode resolve(JsonNode api, JsonNode node) {
    return node.has("$ref") ? api.requiredAt(node.get("$ref").asText().substring(1)) : node;
  }
}
