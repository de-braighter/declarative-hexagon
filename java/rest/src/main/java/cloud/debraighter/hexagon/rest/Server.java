package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Weaver;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Connects the woven resources to the HTTP server of the JDK. */
public final class Server implements AutoCloseable {
  private final RestEndpoint endpoint;
  private final HttpServer http;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  /** Listens on this machine only. Port 0 picks a free port. */
  public Server(int port, Map<String, Weaver.Woven> resources) throws IOException {
    endpoint = new RestEndpoint(resources);
    http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
    http.setExecutor(executor);
    http.createContext("/", this::exchange);
    http.start();
  }

  public URI uri() {
    return URI.create("http://localhost:" + http.getAddress().getPort());
  }

  @Override
  public void close() {
    http.stop(0);
    executor.close();
  }

  private void exchange(HttpExchange exchange) throws IOException {
    try (exchange) {
      URI uri = exchange.getRequestURI();
      RestEndpoint.Answer answer = endpoint.handle(
          exchange.getRequestMethod(), uri.getPath(), uri.getRawQuery(), exchange.getRequestBody().readAllBytes());
      answer.headers().forEach(exchange.getResponseHeaders()::set);
      if (answer.body() == null || exchange.getRequestMethod().equals("HEAD")) {
        exchange.sendResponseHeaders(answer.status(), -1);
        return;
      }
      exchange.getResponseHeaders().set("Content-Type", answer.contentType());
      exchange.sendResponseHeaders(answer.status(), answer.body().length);
      exchange.getResponseBody().write(answer.body());
    }
  }
}
