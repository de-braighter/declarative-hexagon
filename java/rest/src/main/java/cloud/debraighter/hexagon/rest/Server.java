package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Weaver;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Connects the woven resources to the HTTP server of the JDK. */
public final class Server implements AutoCloseable {
  private final Weaver.Application application;
  private final RestEndpoint endpoint;
  /** The host at which people reach the application, or null if only this machine does. */
  private final String host;
  private final HttpServer http;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  /** Listens on this machine only. Port 0 picks a free port. */
  public Server(int port, Map<String, Weaver.Woven> resources) throws IOException {
    this(port, new Weaver.Application(resources, Map.of()));
  }

  /** The same with the files of the application, such as its pages. */
  public Server(int port, Weaver.Application application) throws IOException {
    this.application = application;
    endpoint = new RestEndpoint(application);
    URI address = application.signIn() == null ? null : application.signIn().address();
    host = address == null ? null : address.getAuthority();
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
    application.close();
  }

  /**
   * This server is for this machine. A web site can give its own name the address of this machine, and
   * would then count as the same origin. So only the names of this machine are accepted, or the one public address.
   */
  private boolean known(String named) {
    return named != null && (host != null ? named.equalsIgnoreCase(host)
        : named.matches("(?i)(localhost|127\\.0\\.0\\.1|\\[::1])(:\\d+)?"));
  }

  private void exchange(HttpExchange exchange) throws IOException {
    try (exchange) {
      URI uri = exchange.getRequestURI();
      Map<String, String> headers = new HashMap<>();
      exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
      if (!known(headers.get("host"))) {
        exchange.sendResponseHeaders(421, -1);
        return;
      }
      RestEndpoint.Answer answer = endpoint.handle(new RestEndpoint.Request(
          exchange.getRequestMethod(), uri.getPath(), uri.getRawQuery(), headers, exchange.getRequestBody().readNBytes(RestEndpoint.MAX_BODY + 1)));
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
