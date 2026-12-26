package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.util.ArrayList;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The test skeleton: written once, run for every resource, action and event. It knows nothing but
 * the declarations (OpenAPI, AsyncAPI and the weave file) and talks to the application over HTTP
 * and through the broker. So the same suite runs against any implementation of the same declarations.
 */
abstract class ContractSuite extends HttpContractSuite {
  private static final YAMLMapper YAML = new YAMLMapper();

  /** How many messages the receivers have refused so far. */
  int refused() {
    return broker.failures().size();
  }

  @TestFactory
  Stream<DynamicContainer> everyEventIsWired() throws Exception {
    JsonNode document = openapi();
    return YAML.readTree(weave().toFile()).path("resources").properties().stream()
        .filter(resource -> resource.getValue().has("receive") || resource.getValue().has("send"))
        .map(resource -> {
          String path = resource.getKey();
          Machine machine = new Machine(document, path, resource.getValue());
          var tests = new ArrayList<DynamicTest>();
          resource.getValue().path("receive").properties().forEach(on -> {
            String channel = on.getKey();
            Transition transition = machine.transitions.get(on.getValue().asText());
            if (on.getValue().asText().equals("update")) {
              add(tests, "a message on " + channel + " replaces the item", () -> {
                ObjectNode changed = machine.second.deepCopy();
                changed.put("id", machine.itemIn(machine.routes.keySet().iterator().next()));
                broker.publish(channel, messageFor(channel, changed));
                assertEquals(Http.normalize(changed), http.send("GET", path + "/" + changed.path("id").asText(), "").body());
              });
            } else if (on.getValue().asText().equals("delete")) {
              add(tests, "a message on " + channel + " removes the item", () -> {
                ObjectNode gone = machine.example.deepCopy();
                gone.put("id", machine.itemIn(machine.routes.keySet().iterator().next()));
                broker.publish(channel, messageFor(channel, gone));
                assertEquals(404, http.send("GET", path + "/" + gone.path("id").asText(), "").status());
              });
            } else if (transition == null) {
              add(tests, "a message on " + channel + " is a new item", () -> {
                ObjectNode message = machine.announce(channel);
                JsonNode item = http.send("GET", path + "/" + message.path("id").asText(), "").body();
                machine.example.properties().forEach(sent -> assertEquals(sent.getValue(), item.path(sent.getKey())));
              });
            } else add(tests, "a message on " + channel + " does '" + on.getValue().asText() + "'", () -> {
              String id = machine.itemIn(transition.from().getFirst());
              broker.publish(channel, YAML.createObjectNode().put("id", id));
              assertEquals(transition.to(), http.send("GET", path + "/" + id, "").body().path(machine.state).asText());
            });
            add(tests, "a message on " + channel + " that breaks the contract is rejected", () -> {
              int before = refused();
              int items = ids(path).size();
              broker.publish(channel, YAML.createObjectNode().put("unknownField", 1));
              assertEquals(before + 1, refused());
              assertEquals(items, ids(path).size());
            });
          });
          resource.getValue().path("send").properties().forEach(emit -> {
            String operation = emit.getKey();
            String channel = emit.getValue().asText();
            Transition transition = machine.transitions.get(operation);
            if (transition == null) {
              add(tests, "'" + operation + "' sends one message on " + channel, () -> {
                JsonNode item = create(path, machine.example);
                String id = item.path("id").asText();
                int before = broker.published(channel).size();
                if (operation.equals("update")) item = http.send("PUT", path + "/" + id, machine.second).body();
                if (operation.equals("delete")) assertEquals(204, http.send("DELETE", path + "/" + id, "").status());
                if (operation.equals("create")) before--;
                assertEquals(before + 1, broker.published(channel).size());
                assertEquals(operation.equals("delete") ? id : item.toString(), operation.equals("delete")
                    ? broker.published(channel).getLast().path("id").asText()
                    : Http.normalize(broker.published(channel).getLast()).toString());
              });
              add(tests, "a rejected '" + operation + "' sends nothing", () -> {
                int before = broker.published(channel).size();
                String method = operation.equals("create") ? "POST" : operation.equals("update") ? "PUT" : "DELETE";
                int status = http.send(method, path + (operation.equals("create") ? "" : "/unknown"), "{}").status();
                assertTrue(status == 400 || status == 404);
                assertEquals(before, broker.published(channel).size());
              });
              return;
            }
            add(tests, "'" + operation + "' sends one message on " + channel, () -> {
              String id = machine.itemIn(transition.from().getFirst());
              int before = broker.published(channel).size();
              JsonNode item = machine.act(id, operation).body();
              assertEquals(before + 1, broker.published(channel).size());
              // The message says nothing else than the answer. It may say less.
              JsonNode message = Http.normalize(broker.published(channel).getLast());
              assertFalse(message.isEmpty());
              message.properties().forEach(sent -> assertEquals(item.path(sent.getKey()), sent.getValue()));
            });
            machine.routes.keySet().stream().filter(state -> !transition.from().contains(state)).findFirst()
                .ifPresent(state -> add(tests, "a rejected '" + operation + "' sends nothing", () -> {
                  String id = machine.itemIn(state);
                  int before = broker.published(channel).size();
                  assertEquals(409, machine.act(id, operation).status());
                  assertEquals(before, broker.published(channel).size());
                }));
          });
          return DynamicContainer.dynamicContainer(path, tests);
        });
  }
}
