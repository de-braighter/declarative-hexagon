package cloud.debraighter.hexagon.start;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Tells the environment how the application is. It has a server of its own, so that no path of a contract is taken.
 * It judges no Host header, since the environment asks by an address that nobody else knows, and it answers
 * nothing but a status.
 */
final class Health implements AutoCloseable {
  private static final int OK = 200;
  private static final int NOT_FOUND = 404;
  private static final int METHOD_NOT_ALLOWED = 405;
  private static final int UNAVAILABLE = 503;

  private final BooleanSupplier live;
  private final BooleanSupplier ready;
  private final HttpServer http;

  /**
   * @param live whether the process works. If not, it has to be started again
   * @param ready whether the application takes calls now
   */
  Health(InetSocketAddress place, BooleanSupplier live, BooleanSupplier ready) throws IOException {
    this.live = live;
    this.ready = ready;
    http = HttpServer.create(place, 0);
    http.createContext("/", this::exchange);
    http.start();
  }

  private void exchange(HttpExchange exchange) throws IOException {
    try (exchange) {
      exchange.getResponseHeaders().set("Cache-Control", "no-store");
      exchange.sendResponseHeaders(status(exchange), -1);
    }
  }

  private int status(HttpExchange exchange) {
    if (!List.of("GET", "HEAD").contains(exchange.getRequestMethod())) return METHOD_NOT_ALLOWED;
    return switch (exchange.getRequestURI().getPath()) {
      case "/livez" -> live.getAsBoolean() ? OK : UNAVAILABLE;
      case "/readyz" -> ready.getAsBoolean() && live.getAsBoolean() ? OK : UNAVAILABLE;
      default -> NOT_FOUND;
    };
  }

  @Override
  public void close() {
    http.stop(0);
  }
}
