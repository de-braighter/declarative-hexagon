package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Scenarios.Step;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Scenarios by the tools of an agent. It uses what a tool says of itself, and what the answers before have said. */
final class ToolVisit implements Scenarios.Way {
  private static final ObjectMapper JSON = new ObjectMapper();

  /** Where the application of a scenario runs, and how its door is reached. */
  interface Host {
    Hosted open(Weaver.Application application, InventedPersons persons) throws IOException;
  }

  /** @param server what ends the application, or null where nothing has to */
  record Hosted(McpWire wire, AutoCloseable server) {}

  private final Host host;
  private InventedPersons persons;

  /** The application in this process. */
  ToolVisit() {
    this((application, persons) -> new Hosted(McpWire.of(new RestEndpoint(application), persons), null));
  }

  ToolVisit(Host host) {
    this.host = host;
  }

  @Override
  public SignIn signIn(InventedPersons persons) {
    this.persons = persons;
    return persons;
  }

  @Override
  public String run(Weaver.Application application, List<Step> steps) throws IOException {
    Hosted hosted = host.open(application, persons);
    try {
      Visit visit = new Visit(application, hosted.wire());
      for (Step step : steps) {
        String failure = visit.play(step);
        if (failure != null) return step + ": " + failure;
      }
      return null;
    } finally {
      if (hosted.server() != null) close(hosted.server());
    }
  }

  private final class Visit {
    private final Weaver.Application application;
    private final McpWire wire;
    private final Map<String, String> ids = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** The last answer about an item, by person and item. */
    private final Map<List<String>, JsonNode> seen = new HashMap<>();

    Visit(Weaver.Application application, McpWire wire) {
      this.application = application;
      this.wire = wire;
    }

    private Mcp agent(String person) {
      return new Mcp(wire, person == null ? null : wire.bearer(person));
    }

    private static String tool(String path, Operation<?, ?> operation) {
      return path.substring(1).replaceAll("[^A-Za-z0-9_-]", "_") + "_" + operation.segment();
    }

    private String play(Step step) throws IOException {
      Resource resource = application.at(step.at()).resource();
      Operation<?, ?> operation = step.operation();
      Mcp agent = agent(step.as());
      List<String> who = Arrays.asList(step.as(), step.item());
      boolean changes = step.item() != null && operation != Operation.READ;
      JsonNode looked = null;
      if (changes && !seen.containsKey(who)) looked = look(step, resource, agent, who, ids.get(step.item()));

      String name = tool(step.at(), operation);
      JsonNode shown = agent.tools().get(name);
      if ((step.refused() == 401 || step.refused() == 403) != (shown == null)) return "the tool " + name + (shown == null ? " is not offered" : " is offered");
      JsonNode takes = shown == null ? null : shown.path("inputSchema").path("properties");

      ObjectNode arguments = JSON.createObjectNode();
      ObjectNode values = operation == Operation.LIST ? arguments : JSON.createObjectNode();
      if (step.item() != null) arguments.put("id", ids.get(step.item()));
      JsonNode before = seen.get(who);
      if (changes && resource.versioning().expected()) arguments.put("version", before == null ? "never seen" : before.path("version").asText());
      if (operation == Operation.UPDATE && before != null) {
        before.path("item").properties().stream().filter(one -> takes == null || takes.path("values").path("properties").has(one.getKey()))
            .forEach(one -> values.set(one.getKey(), one.getValue()));
      }
      step.with().properties().forEach(one -> {
        if (one.getValue().isNull()) values.remove(one.getKey());
        else values.set(one.getKey(), value(one.getValue()));
      });
      if (operation == Operation.CREATE || operation == Operation.UPDATE || operation.action && (takes == null ? !values.isEmpty() : takes.has("values"))) {
        arguments.set("values", values);
      }
      JsonNode answer = agent.call(name, arguments);
      if (looked != null && looked.path("isError").asBoolean() && status(answer) == 400) answer = looked; // nothing to fill a form with
      JsonNode body = answer.get("structuredContent");
      if (!JSON.readTree(answer.path("content").path(0).path("text").asText()).equals(body)) return "the text says something else";
      if (step.refused() != 0) return refused(step, answer);
      if (answer.get("isError").asBoolean()) return "refused with " + body;
      if (operation == Operation.LIST) return step.then() == null ? null : list(step, agent, name, arguments, body);
      if (operation == Operation.DELETE) return null;
      if (step.name() != null) {
        String id = body.path("item").path("id").asText();
        ids.put(step.name(), id);
        names.put(id, step.name());
        look(step, resource, agent, Arrays.asList(step.as(), step.name()), id);
      } else if (operation == Operation.READ) {
        seen.put(who, body);
      } else {
        look(step, resource, agent, who, ids.get(step.item()));
      }
      if (step.then() == null) return null;
      for (var expected : step.then().properties()) {
        JsonNode found = body.path("item").path(expected.getKey());
        if (!Scenarios.same(value(expected.getValue()), found)) return expected.getKey() + " must be " + expected.getValue() + ", and is " + found;
      }
      return null;
    }

    private JsonNode look(Step step, Resource resource, Mcp agent, List<String> who, String id) throws IOException {
      if (!resource.operations().contains(Operation.READ)) return null;
      JsonNode answer = agent.call(tool(step.at(), Operation.READ), JSON.createObjectNode().put("id", id));
      if (!answer.get("isError").asBoolean()) seen.put(who, answer.get("structuredContent"));
      return answer;
    }

    private JsonNode value(JsonNode said) {
      return Scenarios.value(said, ids::get);
    }

    private static int status(JsonNode answer) {
      return answer.path("structuredContent").path("status").asInt();
    }

    private static String refused(Step step, JsonNode answer) {
      if (!answer.get("isError").asBoolean()) return "must be refused with " + step.refused() + ", and was done";
      if (status(answer) != step.refused()) return "must be refused with " + step.refused() + ", and was with " + answer.get("structuredContent");
      if (step.property() == null) return null;
      for (JsonNode error : answer.path("structuredContent").path("errors")) {
        if (error.path("property").asText().equals(step.property())
            && (step.place() == null || error.path("at").asText().equals(step.place()))) return null;
      }
      return "the refusal must be about " + step.about();
    }

    private String list(Step step, Mcp agent, String name, ObjectNode arguments, JsonNode body) throws IOException {
      List<String> expected = new ArrayList<>();
      step.then().forEach(one -> expected.add(one.asText()));
      List<String> found = new ArrayList<>();
      body.path("items").forEach(item -> found.add(names.getOrDefault(item.path("id").asText(), "?")));
      while (body.has("total") && found.size() < body.get("total").asInt() && !arguments.has("offset")) {
        agent.call(name, arguments.deepCopy().put("offset", found.size())).path("structuredContent").path("items")
            .forEach(item -> found.add(names.getOrDefault(item.path("id").asText(), "?")));
      }
      if (!step.with().has("sort")) {
        expected.sort(null);
        found.sort(null);
      }
      return expected.equals(found) ? null : "must list " + expected + ", and lists " + found;
    }
  }

  private static void close(AutoCloseable server) throws IOException {
    try {
      server.close();
    } catch (IOException failure) {
      throw failure;
    } catch (Exception failure) {
      throw new IOException(failure);
    }
  }
}
