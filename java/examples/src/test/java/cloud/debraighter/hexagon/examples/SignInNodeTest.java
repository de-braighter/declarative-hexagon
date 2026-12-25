package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The sign-in at a provider against the Node.js build, which reads the provider from the environment as the Java
 * build does. The hook witness of the expenses is given a witness that hears and forgets.
 */
class SignInNodeTest extends SignInSuite {
  private static final Path CODE = Path.of("../../conformance/suites/expenses/code.ts");

  private NodeProcess node;
  private HttpServer witness;

  @Override
  void startApplication(Path weave, String issuer, URI address) throws Exception {
    witness = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    witness.createContext("/seen", exchange -> {
      try (exchange) {
        exchange.getRequestBody().readAllBytes();
        exchange.sendResponseHeaders(204, -1);
      }
    });
    witness.start();
    node = start(weave, issuer, address, "realm_access.roles");
  }

  private NodeProcess start(Path weave, String issuer, URI address, String roles) throws IOException {
    Map<String, String> environment = Map.of(
        "SIGN_IN_ISSUER", issuer,
        "SIGN_IN_CLIENT", CLIENT,
        "SIGN_IN_SECRET", SECRET,
        "SIGN_IN_ROLES", roles,
        "SIGN_IN_ADDRESS", address.toString(),
        "DATABASE_URL", "memory",
        "HEXAGON_WITNESS", "http://127.0.0.1:" + witness.getAddress().getPort() + "/seen");
    return NodeProcess.start(weave, null, environment,
        List.of("--code", CODE.toString(), "--port", String.valueOf(address.getPort())));
  }

  @Override
  void stopApplication() {
    try {
      if (node != null) {
        if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the suite");
        node.close();
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } finally {
      if (witness != null) witness.stop(0);
    }
  }

  /** A second start beside the first, on a free port; its refusal ends it, so it names what it wrote. */
  @Override
  String refusalAtStart(String issuer, URI address) {
    URI other = URI.create("http://localhost:" + freePort());
    return assertThrows(IOException.class, () -> start(EXPENSES, issuer, other, "roles")).getMessage();
  }

  private static int freePort() {
    try (var free = new java.net.ServerSocket(0)) {
      return free.getLocalPort();
    } catch (IOException failure) {
      throw new IllegalStateException(failure);
    }
  }

  @Override
  String logDuring(Steps steps) throws Exception {
    int before = node.errors().length();
    steps.run();
    // The process writes its errors on its own; a moment lets the last line arrive.
    Thread.sleep(200);
    return node.errors().substring(before);
  }
}
