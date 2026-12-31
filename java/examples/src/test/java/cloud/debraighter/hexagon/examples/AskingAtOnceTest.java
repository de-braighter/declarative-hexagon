package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Several persons book one room for the same time at once. The rule counts the bookings, so one of them gets it. */
class AskingAtOnceTest extends WritingAtOnce {
  private static final int ROUNDS = 40;
  private static final int BOOKING_CALLS = 4;
  private static final ObjectMapper JSON = new ObjectMapper();

  AskingAtOnceTest() {
    super("asking");
  }

  @Override
  void check(URI base) throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      HttpResponse<String> made = send(base, "POST", "/rooms", "{\"seats\":4,\"open\":true}").join();
      String room = JSON.readTree(made.body()).path("id").asText();
      List<CompletableFuture<HttpResponse<String>>> booking = new ArrayList<>();
      for (int call = 0; call < BOOKING_CALLS; call++) {
        booking.add(send(base, "POST", "/bookings",
            "{\"room\":\"" + room + "\",\"from\":\"08:0" + call + "\",\"to\":\"09:00\",\"persons\":1}"));
      }
      List<Integer> answers = booking.stream().map(call -> call.join().statusCode()).toList();
      assertEquals(1, answers.stream().filter(status -> status == 201).count(), answers::toString);
      // Who was refused has either lost the race, or came after the booking.
      assertTrue(answers.stream().allMatch(status -> List.of(201, 409, 422).contains(status)), answers::toString);
    }
  }
}
