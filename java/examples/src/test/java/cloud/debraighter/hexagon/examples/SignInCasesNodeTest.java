package cloud.debraighter.hexagon.examples;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The Node.js build, started as a process, must give the answers to the shared cases of the sign-in that Java gives. */
class SignInCasesNodeTest {
  private static final Path CODE = SignInCases.ROOT.resolve("conformance/suites/expenses/code.ts");
  /** The process writes its errors on its own; a moment lets the last line arrive. */
  private static final long LAST_LINE_MILLISECONDS = 200;
  /** How many cases run at once: most of a case's time is a process that starts or a provider that waits. */
  private static final int AT_ONCE = 6;

  @TestFactory
  Stream<DynamicTest> theNodeBuildAnswersTheCasesAsJavaDoes() throws IOException {
    return SignInCases.tests(SignInCasesNodeTest::start, false, AT_ONCE);
  }

  private static SignInCases.Started start(String issuer, URI address) throws IOException {
    HttpServer witness = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    witness.createContext("/seen", exchange -> {
      try (exchange) {
        exchange.getRequestBody().readAllBytes();
        exchange.sendResponseHeaders(204, -1);
      }
    });
    witness.start();
    Map<String, String> environment = Map.of(
        "SIGN_IN_ISSUER", issuer,
        "SIGN_IN_CLIENT", SignInProvider.CLIENT,
        "SIGN_IN_SECRET", SignInProvider.SECRET,
        "SIGN_IN_ROLES", "realm_access.roles",
        "SIGN_IN_ADDRESS", address.toString(),
        "SIGN_IN_PROGRAMS", SignInCases.PROGRAMS,
        "DATABASE_URL", "memory",
        "HEXAGON_WITNESS", "http://127.0.0.1:" + witness.getAddress().getPort() + "/seen");
    NodeProcess node;
    try {
      node = NodeProcess.start(SignInCases.EXPENSES, null, environment,
          List.of("--code", CODE.toString(), "--port", String.valueOf(address.getPort()), "--mcp"));
    } catch (IOException refused) {
      witness.stop(0);
      // The process names no address and writes its refusal to its errors, which the message holds after it.
      throw new IOException(refused.getMessage().replaceFirst("^The Node.js build did not start, it wrote: null\n", "").strip());
    }
    return new SignInCases.Started() {
      @Override
      public String log() throws InterruptedException {
        Thread.sleep(LAST_LINE_MILLISECONDS);
        return node.errors();
      }

      @Override
      public void close() throws InterruptedException {
        try {
          node.close();
        } finally {
          witness.stop(0);
        }
      }
    };
  }
}
