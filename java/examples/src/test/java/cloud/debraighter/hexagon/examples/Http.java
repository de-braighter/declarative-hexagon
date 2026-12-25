package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;

/** A minimal JSON client for the tests. */
record Http(URI base) {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final HttpClient CLIENT =
      HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

  record Answer(int status, JsonNode body, HttpHeaders headers) {}

  Answer send(String method, String path, JsonNode body) throws IOException, InterruptedException {
    return send(method, path, body == null ? "" : body.toString());
  }

  Answer send(String method, String path, String body, String... headers) throws IOException, InterruptedException {
    var request = HttpRequest.newBuilder(base.resolve(path)).header("Content-Type", "application/json")
        .method(method, BodyPublishers.ofString(body));
    if (headers.length > 0) request.headers(headers);
    var response = CLIENT.send(request.build(), BodyHandlers.ofString());
    return new Answer(
        response.statusCode(), response.body().isEmpty() ? null : JSON.readTree(response.body()),
        response.headers());
  }

  record Page(int status, String text, HttpHeaders headers) {}

  /** The answer as text, whatever it holds, such as a page or nothing. */
  Page page(String method, String path, String... headers) throws IOException, InterruptedException {
    var request = HttpRequest.newBuilder(base.resolve(path)).method(method, BodyPublishers.noBody());
    if (headers.length > 0) request.headers(headers);
    var response = CLIENT.send(request.build(), BodyHandlers.ofString());
    return new Page(response.statusCode(), response.body(), response.headers());
  }

  /** Whatever is there, as text. */
  String text(String path, String... headers) throws IOException, InterruptedException {
    var request = HttpRequest.newBuilder(base.resolve(path));
    if (headers.length > 0) request.headers(headers);
    return CLIENT.send(request.build(), BodyHandlers.ofString()).body();
  }

  /** Reads the node again, so that numbers have the same type as in an answer. */
  static JsonNode normalize(JsonNode node) throws IOException {
    return JSON.readTree(node.toString());
  }
}
