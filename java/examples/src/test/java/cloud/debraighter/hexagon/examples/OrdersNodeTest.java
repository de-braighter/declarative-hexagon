package cloud.debraighter.hexagon.examples;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** The orders in the Node.js build, in memory, since it keeps no file, and on PostgreSQL. */
class OrdersNodeTest extends OrdersSuite {
  @Override
  Started start(String kind) throws Exception {
    Map<String, String> environment = kind.equals("file") ? Map.of() : Map.of("DATABASE_URL", Postgres.schema());
    NodeProcess node = NodeProcess.start(ORDERS.resolve("weave.yaml"), null, environment,
        List.of("--persons", ORDERS.resolve("persons.yaml").toString()));
    return new Started() {
      @Override
      public URI uri() {
        return node.uri();
      }

      @Override
      public String start() {
        return node.start();
      }

      @Override
      public void close() throws InterruptedException {
        node.close();
      }
    };
  }
}
