package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * An item is deleted while others begin to name it, in both builds and in each store. Whoever comes first, no item may
 * name one that is gone.
 */
class ReferencesAtOnceTest {
  private static final Path WEAVE = Path.of("../../conformance/http/fixtures/references/weave.yaml");
  private static final int ROUNDS = 40;
  private static final int NAMING_CALLS = 3;
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final HttpClient CLIENT = HttpClient.newHttpClient();

  @Test
  void javaInMemory() throws Exception {
    java("references-at-once");
  }

  @Test
  void nodeInMemory() throws Exception {
    node(Map.of());
  }

  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void javaInPostgres() throws Exception {
    java(Postgres.schema());
  }

  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = ".+")
  void nodeInPostgres() throws Exception {
    node(Map.of("DATABASE_URL", Postgres.schema()));
  }

  private static void java(String address) throws Exception {
    Server server = Start.start(WEAVE, 0, address, new InMemoryBroker());
    try {
      nobodyNamesWhatIsGone(server.uri());
    } finally {
      server.close();
    }
  }

  private static void node(Map<String, String> environment) throws Exception {
    NodeProcess node = NodeProcess.start(WEAVE, null, environment);
    try {
      nobodyNamesWhatIsGone(node.uri());
    } finally {
      node.close();
    }
  }

  private static void nobodyNamesWhatIsGone(URI base) throws Exception {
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

  private static CompletableFuture<HttpResponse<String>> send(URI base, String method, String path, String body) {
    HttpRequest request = HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + path))
        .header("Content-Type", "application/json")
        .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body)).build();
    return CLIENT.sendAsync(request, BodyHandlers.ofString());
  }
}
