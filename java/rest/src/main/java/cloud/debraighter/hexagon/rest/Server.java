package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Weaver;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Connects the woven resources to the HTTP server of the JDK. */
public final class Server implements AutoCloseable {
  /** How often a stopping server looks whether the last call has its answer. */
  private static final Duration PAUSE = Duration.ofMillis(20);

  private final Weaver.Application application;
  private final RestEndpoint endpoint;
  private final int maxRequestBytes;
  /** The host at which people reach the application, or null if only this machine does. */
  private final String host;
  private final HttpServer http;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
  /** The calls that wait for their answer. */
  private final AtomicInteger underWay = new AtomicInteger();
  private volatile boolean stopping;

  /** Listens on this machine only. Port 0 picks a free port. */
  public Server(int port, Map<String, Weaver.Woven> resources) throws IOException {
    this(port, new Weaver.Application(resources, Map.of()));
  }

  /** The same with the files of the application, such as its pages. */
  public Server(int port, Weaver.Application application) throws IOException {
    this(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), application,
        application.signIn() == null ? null : application.signIn().address());
  }

  /**
   * Listens where it is told to, which may be every address of this machine.
   *
   * @param address where people reach the application, or null if only this machine does
   */
  public Server(InetSocketAddress place, Weaver.Application application, URI address) throws IOException {
    this(place, application, address, RestEndpoint.DEFAULT_MAX_REQUEST_BYTES);
  }

  /** @param maxRequestBytes how many bytes a request may hold */
  public Server(InetSocketAddress place, Weaver.Application application, URI address, int maxRequestBytes) throws IOException {
    this.application = application;
    this.maxRequestBytes = maxRequestBytes;
    endpoint = new RestEndpoint(application, maxRequestBytes);
    host = address == null ? null : address.getAuthority();
    http = HttpServer.create(place, 0);
    http.setExecutor(executor);
    http.createContext("/", this::exchange);
    http.start();
  }

  public URI uri() {
    return URI.create("http://localhost:" + http.getAddress().getPort());
  }

  /**
   * Answers no new call and waits for those under way. If they take longer, they are cut off, and the application stays
   * open since they may still work with it: the process should end then. Otherwise {@link #close} ends the application.
   *
   * @return whether every call got its answer
   */
  public boolean finish(Duration patience) throws InterruptedException {
    stopping = true;
    // The server of the JDK would wait the whole time if there is no call at all, and does not say whether it cut one off.
    long end = System.nanoTime() + patience.toNanos();
    while (underWay.get() > 0 && System.nanoTime() < end) Thread.sleep(PAUSE);
    boolean complete = underWay.get() == 0;
    http.stop(0);
    return complete;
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
    underWay.incrementAndGet();
    try (exchange) {
      if (stopping) {
        exchange.getResponseHeaders().set("Connection", "close");
        exchange.sendResponseHeaders(503, -1);
        return;
      }
      URI uri = exchange.getRequestURI();
      Map<String, String> headers = new HashMap<>();
      exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
      if (!known(headers.get("host"))) {
        exchange.sendResponseHeaders(421, -1);
        return;
      }
      RestEndpoint.Answer answer = endpoint.handle(new RestEndpoint.Request(
          exchange.getRequestMethod(), uri.getPath(), uri.getRawQuery(), headers, exchange.getRequestBody().readNBytes(maxRequestBytes + 1)));
      answer.headers().forEach(exchange.getResponseHeaders()::set);
      if (answer.body() == null || exchange.getRequestMethod().equals("HEAD")) {
        exchange.sendResponseHeaders(answer.status(), -1);
        return;
      }
      exchange.getResponseHeaders().set("Content-Type", answer.contentType());
      exchange.sendResponseHeaders(answer.status(), answer.body().length);
      exchange.getResponseBody().write(answer.body());
    } finally {
      underWay.decrementAndGet();
    }
  }
}
