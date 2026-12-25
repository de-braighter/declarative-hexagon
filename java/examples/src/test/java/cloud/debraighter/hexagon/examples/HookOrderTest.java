package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

/**
 * Java and Node.js run the hooks of a resource in the same order: in the use case and in the store, before and
 * after the work, also where a call ends early. Each build tells every hook it runs, and the test compares.
 */
class HookOrderTest {
  private static final Path WEAVE = Path.of("../../conformance/suites/hooks/weave.yaml");
  private static final Path CODE = Path.of("../../conformance/suites/hooks/code.ts");
  private static final List<String> HOOKS = List.of("useBefore", "useAfter", "storeBefore", "storeAfter");
  private static final String TITLE = "{\"title\":\"%s\"}";

  @Test
  void bothBuildsRunTheHooksInTheSameOrder() throws Exception {
    List<String> java = Collections.synchronizedList(new ArrayList<>());
    try (Server server = new Server(0, Weaver.weave(WEAVE, registry(java)))) {
      calls(new Http(server.uri()), java);
    }
    List<String> node = Collections.synchronizedList(new ArrayList<>());
    HttpServer trace = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    trace.createContext("/trace", exchange -> {
      try (exchange) {
        node.add(exchange.getRequestURI().getQuery());
        exchange.sendResponseHeaders(204, -1);
      }
    });
    trace.start();
    String address = "http://127.0.0.1:" + trace.getAddress().getPort() + "/trace";
    NodeProcess process = NodeProcess.start(WEAVE, null, Map.of("HEXAGON_TRACE", address), List.of("--code", CODE.toString()));
    try {
      calls(new Http(process.uri()), node);
    } finally {
      process.close();
      trace.stop(0);
    }
    assertEquals(String.join("\n", java), String.join("\n", node));
  }

  private static Registry registry(List<String> told) {
    JdbcDataSource database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    Registry registry = new Registry(RestDelegate.aspect(), CrudDelegate.aspect(), ApprovalDelegate.aspect(),
        SqlStoreDelegate.aspect(database));
    for (String name : HOOKS) {
      registry.hook(name, Object.class, Object.class, call -> told.add(name + "." + call.operation().name));
    }
    return registry;
  }

  /** Each call, and the answer it got, so that a difference shows where it starts. */
  private static void calls(Http http, List<String> told) throws Exception {
    String task = "/tasks/" + answer(http, told, "POST", "/tasks", TITLE.formatted("First")).body().path("id").asText();
    String tag = answer(http, told, "GET", task, "").headers().firstValue("ETag").orElseThrow();
    answer(http, told, "GET", "/tasks", "");
    answer(http, told, "GET", "/tasks/none", "");
    answer(http, told, "PUT", task, TITLE.formatted("Second"), "If-Match", "\"old\"");
    answer(http, told, "PUT", task, TITLE.formatted("Second"), "If-Match", tag);
    answer(http, told, "POST", task + "/finish", "", "If-Match", "*");
    answer(http, told, "POST", task + "/finish", "", "If-Match", "*");
    answer(http, told, "PUT", "/tasks/none", TITLE.formatted("Third"), "If-Match", "*");
    answer(http, told, "DELETE", task, "", "If-Match", "\"old\"");
    answer(http, told, "DELETE", task, "", "If-Match", "*");
    answer(http, told, "DELETE", task, "", "If-Match", "*");
  }

  private static Http.Answer answer(Http http, List<String> told, String method, String path, String body,
      String... headers) throws Exception {
    Http.Answer answer = http.send(method, path, body, headers);
    told.add(method + " " + path.replaceAll("/tasks/[0-9a-f-]{36}", "/tasks/{id}") + " " + answer.status());
    return answer;
  }
}
