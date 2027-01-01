package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/** Several bills are made and sent at once, and some calls fail. No number may be missing, and none given twice. */
class NumbersAtOnceTest extends WritingAtOnce {
  private static final int ROUNDS = 15;
  private static final int BILLS = 4;
  private static final int FIRST_ENTRY = 100;
  private static final ObjectMapper JSON = new ObjectMapper();

  NumbersAtOnceTest() {
    super("numbers");
  }

  @Override
  void check(URI base) throws Exception {
    List<String> numbers = new ArrayList<>();
    List<Integer> entries = new ArrayList<>();
    for (int round = 0; round < ROUNDS; round++) {
      List<JsonNode> made = bodiesOf(IntStream.range(0, BILLS)
          .mapToObj(bill -> send(base, "POST", "/bills", "{\"amount\":1}")).toList(), 201);
      made.forEach(bill -> entries.add(bill.path("entry").asInt()));
      // A bill without a date takes no number, so the others close up.
      List<CompletableFuture<HttpResponse<String>>> sending = new ArrayList<>();
      CompletableFuture<HttpResponse<String>> refused = null;
      for (JsonNode bill : made) {
        String path = "/bills/" + bill.path("id").asText() + "/send";
        if (refused == null) {
          refused = send(base, "POST", path, "{}");
        } else {
          sending.add(send(base, "POST", path, "{\"issued\":\"2026-12-31\"}"));
        }
      }
      bodiesOf(sending, 200).forEach(bill -> numbers.add(bill.path("number").asText()));
      assertEquals(422, refused.join().statusCode());
    }
    assertEquals(IntStream.range(0, entries.size()).mapToObj(count -> FIRST_ENTRY + count).toList(),
        entries.stream().sorted().toList());
    assertEquals(IntStream.rangeClosed(1, numbers.size()).mapToObj("R-2026-%04d"::formatted).toList(),
        numbers.stream().sorted().toList());
  }

  /** The items of the answers. A call may lose the race and is then told so, but here none writes what another does. */
  private static List<JsonNode> bodiesOf(List<CompletableFuture<HttpResponse<String>>> calls, int status)
      throws Exception {
    List<JsonNode> bodies = new ArrayList<>();
    for (CompletableFuture<HttpResponse<String>> call : calls) {
      HttpResponse<String> answer = call.join();
      assertTrue(answer.statusCode() == status, answer::body);
      bodies.add(JSON.readTree(answer.body()));
    }
    return bodies;
  }
}
