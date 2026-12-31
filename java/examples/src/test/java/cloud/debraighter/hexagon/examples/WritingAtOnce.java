package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Several calls at the same time to one application, in both builds and in each store. */
abstract class WritingAtOnce {
  private static final HttpClient CLIENT = HttpClient.newHttpClient();
  private final Path weave;

  /** @param fixture the folder of a fixture of the shared cases */
  WritingAtOnce(String fixture) {
    this.weave = Path.of("../../conformance/http/fixtures/" + fixture + "/weave.yaml");
  }

  /** Sends the calls and checks what must hold, whoever comes first. */
  abstract void check(URI base) throws Exception;

  @Test
  void javaInMemory() throws Exception {
    java(getClass().getSimpleName());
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

  private void java(String address) throws Exception {
    Server server = Start.start(weave, 0, address, new InMemoryBroker());
    try {
      check(server.uri());
    } finally {
      server.close();
    }
  }

  private void node(Map<String, String> environment) throws Exception {
    NodeProcess node = NodeProcess.start(weave, null, environment);
    try {
      check(node.uri());
    } finally {
      node.close();
    }
  }

  static CompletableFuture<HttpResponse<String>> send(URI base, String method, String path, String body) {
    HttpRequest request = HttpRequest.newBuilder(URI.create(base.toString().replaceAll("/$", "") + path))
        .header("Content-Type", "application/json")
        .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body)).build();
    return CLIENT.sendAsync(request, BodyHandlers.ofString());
  }
}
