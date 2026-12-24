package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** An order with lines, a total and a rejection that needs a reason, all of it declared. */
class OrdersTest {
  private static final Path ORDERS = Path.of("../../example/orders").toAbsolutePath();

  private static final InventedPersons PERSONS =
      new InventedPersons(Map.of("Clara", Set.of("ORDER_CREATOR"), "Martin", Set.of("ORDER_APPROVER")));
  /** With the key and without a person. */
  private static final String COOKIE = PERSONS.answer(
      new SignIn.Request("GET", "/sign-in", PERSONS.start().split("\\?")[1], Map.of())).headers().get("Set-Cookie").split(";")[0];

  @TempDir Path directory;

  /** ScenariosTest runs them in memory, McpTest as an agent and PageScenariosTest in a browser. */
  @Test
  @EnabledIfEnvironmentVariable(named = "POSTGRES_URL", matches = ".+")
  void theScenariosHoldOnPostgres() throws Exception {
    List<Scenarios.Result> results = Scenarios.read(ORDERS.resolve("scenarios.yaml"))
        .run(ORDERS.resolve("weave.yaml"), name -> Start.registry(Postgres.schema(), new InMemoryBroker()));
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  private Server start(String kind) throws Exception {
    String address = kind.equals("file") ? "jdbc:h2:file:" + directory.resolve("data").toAbsolutePath() : Postgres.schema();
    return Start.start(ORDERS.resolve("weave.yaml"), 0, address, new InMemoryBroker(), PERSONS);
  }

  /** Every request as one of the invented persons. */
  private record As(Http http, String cookie) {
    Http.Answer send(String method, String path, String body, String... headers) throws Exception {
      List<String> all = new ArrayList<>(List.of("Cookie", cookie, "Sec-Fetch-Site", "same-origin"));
      all.addAll(List.of(headers));
      return http.send(method, path, body, all.toArray(String[]::new));
    }

    String tag(String path) throws Exception {
      return send("GET", path, "").headers().firstValue("ETag").orElseThrow();
    }
  }

  private static As as(Server server, String person) throws Exception {
    return new As(new Http(server.uri()), COOKIE + "." + person);
  }

  /** A second calculation in whole numbers, in the smallest unit of a price. -Dchanges=500 makes more of them. */
  @ParameterizedTest
  @MethodSource("cloud.debraighter.hexagon.examples.LastingTest#databases")
  void theTotalIsAlwaysTheSumOfTheLines(String kind) throws Exception {
    Random random = new Random(20261224);
    int changes = Integer.getInteger("changes", 100);
    try (Server server = start(kind)) {
      As clara = as(server, "Clara");
      As martin = as(server, "Martin");
      List<String> open = new ArrayList<>();
      Map<String, BigInteger> totals = new HashMap<>();
      for (int i = 1; i <= changes; i++) {
        if (i % 10 == 0) {
          String path = open.remove(random.nextInt(open.size()));
          Http.Answer rejected = martin.send("POST", path + "/reject", "{\"reason\":\"There is no more budget this year\"}", "If-Match", martin.tag(path));
          assertEquals(200, rejected.status());
          assertTotal(totals.get(path), rejected.body());
          continue;
        }
        StringBuilder lines = new StringBuilder();
        BigInteger expected = BigInteger.ZERO;
        for (int line = 0, many = 1 + random.nextInt(20); line < many; line++) {
          long units = random.nextInt(100_000_000);
          int quantity = 1 + random.nextInt(500);
          expected = expected.add(BigInteger.valueOf(units).multiply(BigInteger.valueOf(quantity)));
          lines.append(line == 0 ? "" : ",").append("{\"sku\":\"A").append(line).append("\",\"quantity\":").append(quantity)
              .append(",\"unitPrice\":").append(BigDecimal.valueOf(units, 4).toPlainString()).append('}');
        }
        String order = "{\"customer\":\"Post\",\"deliveryType\":\"STANDARD\",\"feeConfirmed\":false,\"currency\":\"CHF\""
            + (i % 5 == 0 ? ",\"total\":1" : i % 5 == 1 ? ",\"total\":0.5" : "") + ",\"lines\":[" + lines + "]}";
        boolean change = !open.isEmpty() && random.nextBoolean();
        String path = change ? open.get(random.nextInt(open.size())) : "/orders";
        Http.Answer answer = change ? clara.send("PUT", path, order, "If-Match", clara.tag(path)) : clara.send("POST", path, order);
        assertEquals(change ? 200 : 201, answer.status(), () -> "" + answer.body());
        if (!change) open.add(path = "/orders/" + answer.body().path("id").asText());
        totals.put(path, expected);
        assertTotal(expected, answer.body());
        assertTotal(expected, clara.send("GET", path, "").body());
      }
    }
  }

  private static void assertTotal(BigInteger units, JsonNode order) {
    assertEquals(0, new BigDecimal(units, 4).compareTo(order.path("total").decimalValue()), order::toString);
  }

  /** The rule has seen one state of the order, and only this one may be rejected. */
  @ParameterizedTest
  @MethodSource("cloud.debraighter.hexagon.examples.LastingTest#databases")
  void nobodyGetsAroundTheLimit(String kind) throws Exception {
    String small = order(1);
    String large = order(1000);
    try (Server server = start(kind); var pool = Executors.newFixedThreadPool(2)) {
      As clara = as(server, "Clara");
      As martin = as(server, "Martin");
      for (int i = 0; i < 100; i++) {
        String path = "/orders/" + clara.send("POST", "/orders", small).body().path("id").asText();
        String tag = clara.tag(path);
        Callable<Http.Answer> reject = () -> martin.send("POST", path + "/reject", "{\"reason\":\"Too expensive\"}", "If-Match", tag);
        Callable<Http.Answer> change = () -> clara.send("PUT", path, large, "If-Match", tag);
        List<Integer> answers = new ArrayList<>();
        for (var answer : pool.invokeAll(List.of(reject, i % 2 == 0 ? reject : change))) answers.add(answer.get().status());
        assertEquals(1, answers.stream().filter(status -> status == 200).count(), answers::toString);
        assertTrue(answers.stream().allMatch(status -> List.of(200, 409, 412, 422).contains(status)), answers::toString);
        JsonNode now = clara.send("GET", path, "").body();
        assertTrue(now.path("total").asInt() == 1 || now.path("status").asText().equals("SUBMITTED"), now::toString);
      }
    }
  }

  private static String order(int price) {
    return "{\"customer\":\"Post\",\"deliveryType\":\"STANDARD\",\"feeConfirmed\":false,\"currency\":\"CHF\",\"lines\":[{\"sku\":\"PEN\",\"quantity\":1,\"unitPrice\":" + price + "}]}";
  }
}
