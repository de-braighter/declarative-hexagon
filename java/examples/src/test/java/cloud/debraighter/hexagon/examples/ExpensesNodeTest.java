package cloud.debraighter.hexagon.examples;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The suite of the expenses against the Node.js build, with the persons of example/expenses/persons.yaml. Its hook
 * witness comes from the module of handwritten code in conformance/suites/expenses/: it tells this test over HTTP
 * who acted.
 */
class ExpensesNodeTest extends InventedPersonsSuite {
  private static final Path CODE = Path.of("../../conformance/suites/expenses/code.ts");
  private static final Path PERSONS = EXPENSES.resolve("persons.yaml");

  private NodeProcess node;
  private HttpServer witness;

  @Override
  URI start(Path weave) throws Exception {
    witness = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    witness.createContext("/seen", exchange -> {
      try (exchange) {
        SEEN.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        exchange.sendResponseHeaders(204, -1);
      }
    });
    witness.start();
    String address = "http://127.0.0.1:" + witness.getAddress().getPort() + "/seen";
    node = NodeProcess.start(weave, null, Map.of("HEXAGON_WITNESS", address),
        List.of("--code", code(CODE), "--persons", PERSONS.toString()));
    return node.uri();
  }

  /** The module of handwritten code as the command line names it, for the outermost weave file. */
  String code(Path module) {
    return module.toString();
  }

  @Override
  String startAddress() {
    return node.start();
  }

  @Override
  void stop() {
    try {
      if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the suite");
      node.close();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } finally {
      witness.stop(0);
    }
  }
}
