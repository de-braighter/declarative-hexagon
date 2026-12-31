package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * An item is deleted while others begin to name it. Whoever comes first, no item may
 * name one that is gone.
 */
class ReferencesAtOnceTest extends WritingAtOnce {
  private static final int ROUNDS = 40;
  private static final int NAMING_CALLS = 3;
  private static final ObjectMapper JSON = new ObjectMapper();

  ReferencesAtOnceTest() {
    super("references");
  }

  @Override
  void check(URI base) throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      HttpResponse<String> made = send(base, "POST", "/persons", "{\"name\":\"Ada\"}").join();
      String person = JSON.readTree(made.body()).path("id").asText();
      List<CompletableFuture<HttpResponse<String>>> naming = new ArrayList<>();
      for (int call = 0; call < NAMING_CALLS; call++) {
        naming.add(send(base, "POST", "/deliveries", "{\"customer\":\"" + person + "\",\"kilos\":1}"));
      }
      int deleted = send(base, "DELETE", "/persons/" + person, null).join().statusCode();
      List<Integer> answers = naming.stream().map(call -> call.join().statusCode()).toList();
      assertTrue(answers.stream().allMatch(status -> status == 201 || status == 422), answers::toString);
      assertEquals(answers.contains(201) ? 409 : 204, deleted, () -> "The deliveries answered " + answers);
    }
  }
}
