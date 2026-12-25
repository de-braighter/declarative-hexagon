package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

/**
 * A hook may change the call in place, replace its input or refuse it, and Java and Node.js answer alike. Node.js
 * gets the hooks of conformance/suites/hook-changes/code.ts, Java the same hooks below.
 */
class HookChangeTest {
  private static final Path WEAVE = Path.of("../../conformance/suites/hook-changes/weave.yaml");
  private static final Path CODE = Path.of("../../conformance/suites/hook-changes/code.ts");
  private static final int UNPROCESSABLE = 422;

  @Test
  void bothBuildsAnswerTheChangesOfAHookAlike() throws Exception {
    List<String> java;
    try (Server server = new Server(0, Weaver.weave(WEAVE, registry()))) {
      java = answers(new Http(server.uri()));
    }
    NodeProcess node = NodeProcess.start(WEAVE, null, Map.of(), List.of("--code", CODE.toString()));
    try {
      assertEquals(String.join("\n", java), String.join("\n", answers(new Http(node.uri()))));
    } finally {
      node.close();
    }
  }

  private static Registry registry() {
    JdbcDataSource database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    return new Registry(RestDelegate.aspect(), CrudDelegate.aspect(), ApprovalDelegate.aspect(),
        SqlStoreDelegate.aspect(database))
        .hook("stamp", ObjectNode.class, ObjectNode.class, call -> call.input().put("note", "stamped").put("price", 2))
        .hook("replace", ObjectNode.class, ObjectNode.class, call -> {
          if (call.input().path("title").asText().equals("replace me")) {
            call.input(call.input().deepCopy().put("title", "Replaced"));
          }
        })
        .hook("refuse", Object.class, Object.class, call -> {
          throw new Problem(UNPROCESSABLE, "Not today");
        });
  }

  /** The status and the body of each answer, with the ids made the same. */
  private static List<String> answers(Http http) throws Exception {
    List<String> answers = new ArrayList<>();
    var first = http.send("POST", "/tasks", "{\"title\":\"First\",\"price\":1.50}");
    String task = "/tasks/" + first.body().path("id").asText();
    answers.add(textOf(first));
    var replaced = http.send("POST", "/tasks", "{\"title\":\"replace me\"}");
    String other = "/tasks/" + replaced.body().path("id").asText();
    answers.add(textOf(replaced));
    answers.add(textOf(http.send("PUT", task, "{\"title\":\"replace me\"}", "If-Match", "*")));
    answers.add(textOf(http.send("POST", other + "/finish", "", "If-Match", "*")));
    answers.add(textOf(http.send("GET", other, "")));
    answers.add(textOf(http.send("DELETE", task, "", "If-Match", "*")));
    answers.add(textOf(http.send("GET", task, "")));
    return answers.stream().map(answer -> answer.replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", "{id}")).toList();
  }

  private static String textOf(Http.Answer answer) {
    return answer.status() + " " + answer.body();
  }
}
