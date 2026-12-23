package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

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
