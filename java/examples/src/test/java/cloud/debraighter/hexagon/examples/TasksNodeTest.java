package cloud.debraighter.hexagon.examples;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The suite of the tasks against the Node.js build. Its hook meet comes from the module of handwritten code in
 * conformance/suites/tasks/: it asks this test over HTTP, which holds the meeting of two callers, and waits.
 */
class TasksNodeTest extends TasksSuite {
  private static final Path CODE = Path.of("../../conformance/suites/tasks/code.ts");

  private NodeProcess node;
  private HttpServer meetings;
  /** How often the hook has asked, so the suite cannot pass with a hook that never ran. */
  private final AtomicInteger asked = new AtomicInteger();

  @Override
  URI start(Path weave) throws Exception {
    meetings = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    // Two callers wait here at once, so each needs a thread of its own.
    meetings.setExecutor(Executors.newCachedThreadPool());
    meetings.createContext("/meet", exchange -> {
      try (exchange) {
        asked.incrementAndGet();
        meet();
        exchange.sendResponseHeaders(204, -1);
      }
    });
    meetings.start();
    String address = "http://127.0.0.1:" + meetings.getAddress().getPort() + "/meet";
    node = NodeProcess.start(weave, null, Map.of("HEXAGON_MEETING", address), List.of("--code", CODE.toString()));
    return node.uri();
  }

  @Override
  void stop() {
    try {
      if (!node.isAlive()) throw new AssertionError("The Node.js build ended during the suite");
      if (asked.get() == 0) throw new AssertionError("The hook meet of the Node.js build never ran");
      node.close();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } finally {
      meetings.stop(0);
    }
  }
}
