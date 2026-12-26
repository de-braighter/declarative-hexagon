package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Scenarios;
import cloud.debraighter.hexagon.start.Start;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The door of agents in the Java build, in this process: the suite, and what only Java's code can set up. */
class McpTest extends McpSuite {
  private static final InventedPersons INVENTED = new InventedPersons(PERSONS.entrySet().stream()
      .collect(Collectors.toMap(Map.Entry::getKey, person -> new LinkedHashSet<>(person.getValue()))));

  private static Registry registry() {
    return Library.code(Start.registry(UUID.randomUUID().toString(), new InMemoryBroker())).with(Shop::register).with(McpDoor.aspect());
  }

  private static Function<String, Registry> registries(Registry whole, List<String> libraryParts) {
    return part -> part.isEmpty() ? whole
        : libraryParts.contains(part) ? Library.code(Start.part(UUID.randomUUID() + part, new InMemoryBroker()))
            : Start.part(UUID.randomUUID() + part, new InMemoryBroker());
  }

  private static Mcp agentOf(Path weave, Registry whole, List<String> libraryParts, String person) throws IOException {
    McpWire wire = McpWire.of(new RestEndpoint(Weaver.application(weave, registries(whole.signIn(INVENTED), libraryParts))), INVENTED);
    return new Mcp(wire, person == null ? null : wire.bearer(person));
  }

  @Override
  Mcp agent(Path weave, String person, List<String> libraryParts) throws IOException {
    return agentOf(weave, registry(), libraryParts, person);
  }

  @Override
  Mcp broken(Path weave) throws IOException {
    Registry registry = registry();
    registry.hook("broken", ObjectNode.class, ObjectNode.class, call -> {
      throw new IllegalStateException("the secret");
    });
    return agentOf(weave, registry, List.of(), null);
  }

  @Override
  String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> agent(weave, null)).getMessage();
  }

  @Override
  McpWire withoutDoor(Path weave) throws IOException {
    var without = Weaver.application(weave, Start.registry("" + UUID.randomUUID(), new InMemoryBroker()));
    return McpWire.of(new RestEndpoint(without), INVENTED);
  }

  @Override
  String rawAnswer(Path weave, String request) throws IOException {
    try (Server server = new Server(0, Weaver.application(weave, registry()));
        Socket socket = new Socket("localhost", server.uri().getPort())) {
      socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
      return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"expenses", "tasks", "library", "orders"})
  void theExampleKeepsItsPromisesToAnAgent(String example) throws IOException {
    List<Scenarios.Result> results = Scenarios.read(EXAMPLES.resolve(example + "/scenarios.yaml")).run(EXAMPLES.resolve(example + "/weave.yaml"),
        name -> Library.code(Start.registry(name, new InMemoryBroker())).with(McpDoor.aspect()), new ToolVisit());
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  /** An agent hears who it acts for in a part too, and finds its tools by their whole path. */
  @ParameterizedTest
  @ValueSource(strings = {"", "/office"})
  void aPartKeepsItsPromisesToAnAgent(String at) throws IOException {
    Path expenses = EXAMPLES.resolve("expenses");
    List<Scenarios.Result> results = Scenarios.read(Wrapped.scenarios(expenses, at)).runParts(
        Wrapped.file(expenses.resolve("weave.yaml"), at), name -> {
          var plain = Start.registries(name, new InMemoryBroker());
          return part -> part.isEmpty() ? plain.apply(part).with(McpDoor.aspect()) : plain.apply(part);
        }, new ToolVisit());
    assertEquals(List.of(), results.stream().filter(result -> result.failure() != null).toList());
  }

  private static ObjectNode object() {
    return Mcp.JSON.createObjectNode();
  }

  /** The names of two persons can be the same, but not what they have left. */
  @Test
  void whoHasTheSameNameIsStillSomebodyElse() throws IOException {
    SignIn twins = new SignIn() {
      @Override
      public Person person(Request request) {
        return null;
      }

      @Override
      public Person agent(Request request) {
        return new Person() {
          @Override
          public String name() {
            return "Sam";
          }

          @Override
          public String id() {
            return request.headers().get("authorization");
          }

          @Override
          public boolean has(String role) {
            return false;
          }
        };
      }
    };
    RestEndpoint endpoint = new RestEndpoint(Weaver.application(EXAMPLES.resolve("expenses/weave.yaml"), registry().signIn(twins)));
    Mcp busy = new Mcp(McpWire.of(endpoint, INVENTED), "one");
    for (int call = 0; call < 600; call++) busy.ask("policies_list", object());
    assertEquals(429, busy.ask("policies_list", object()).status());
    assertEquals(200, new Mcp(McpWire.of(endpoint, INVENTED), "other").ask("policies_list", object()).status());
  }
}
