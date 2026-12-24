package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every aspect works alone. What is around it is written by hand here, as an application could do. */
class AspectsTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path SALES = Path.of("../../example/masterdata/sales").toAbsolutePath();
  private static final Path CATALOG = Path.of("../../example/masterdata/catalog").toAbsolutePath();

  @TempDir Path directory;

  /** A part of the application's own, with a map as its store. */
  private static final class Own extends Part {
    final Map<String, ObjectNode> items;

    Own(Resource resource, Hook.Layer layer, Map<String, ObjectNode> items) {
      super(resource, layer);
      this.items = items;
    }

    @Override
    protected void list(Call<Query, Page> call) {
      call.output(new Page(List.copyOf(items.values()), items.size()));
    }

    @Override
    protected void create(Call<ObjectNode, ObjectNode> call) {
      if (!call.input().has("id")) call.input().put("id", "own-" + items.size());
      items.put(call.input().path("id").asText(), call.input());
      call.output(call.input());
    }

    @Override
    protected void read(Call<String, ObjectNode> call) {
      ObjectNode item = items.get(call.input());
      call.output(item == null ? null : item.deepCopy());
    }

    @Override
    protected void update(Call<ObjectNode, ObjectNode> call) {
      create(call);
    }
  }

  private final Map<String, ObjectNode> items = new TreeMap<>();

  private Weaver.Woven weave(String path, String weave, Registry registry) throws Exception {
    return Weaver.weave(Files.writeString(directory.resolve("weave.yaml"), weave), registry).get(path);
  }

  @Test
  void restAlone() throws Exception {
    Registry registry = new Registry(RestDelegate.aspect())
        .useCase("own", (resource, driven) -> new Own(resource, Hook.Layer.USECASE, items));
    var woven = weave("/products", "openapi: " + CATALOG + "/openapi.yaml\nresources: { /products: { usecase: own } }", registry);
    try (Server server = new Server(0, Map.of("/products", woven))) {
      Http http = new Http(server.uri());
      assertEquals(201, http.send("POST", "/products", "{\"name\":\"Lamp\"}").status());
      assertEquals(400, http.send("POST", "/products", "{\"nam\":\"Lamp\"}").status());
      assertEquals("Lamp", http.send("GET", "/products", "").body().path(0).path("name").asText());
    }
  }

  /** No OpenAPI contract, no REST, no CRUD and no database. */
  @Test
  void receivingMessagesAlone() throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    Registry registry = new Registry(MessageDelegate.aspect(broker))
        .useCase("own", (resource, driven) -> new Own(resource, Hook.Layer.USECASE, items));
    var woven = weave("/products", "asyncapi: " + SALES + "/asyncapi.yaml\n"
        + "resources: { /products: { usecase: own, receive: { product.created: create } } }", registry);
    assertNull(woven.adapter());
    broker.publish("product.created", JSON.createObjectNode().put("id", "1").put("name", "Lamp"));
    broker.publish("product.created", JSON.createObjectNode().put("id", "2"));
    assertEquals(List.of("1"), List.copyOf(items.keySet()));
    assertEquals(1, broker.failures().size());
  }

  /** Such a resource is not there for HTTP, and mistakes of both files and code are reported together. */
  @Test
  void whatLivesOnMessagesIsNotFoundOverHttp() throws Exception {
    Registry registry = new Registry(MessageDelegate.aspect(new InMemoryBroker()))
        .useCase("own", (resource, driven) -> new Own(resource, Hook.Layer.USECASE, items));
    var woven = weave("/products", "asyncapi: " + SALES + "/asyncapi.yaml\n"
        + "resources: { /products: { usecase: own, receive: { product.created: create } } }", registry);
    try (Server server = new Server(0, Map.of("/products", woven))) {
      assertEquals(404, new Http(server.uri()).send("GET", "/products", "").status());
    }
    var error = assertThrows(IllegalArgumentException.class, () -> weave("/products", "openapi: " + CATALOG
        + "/openapi.yaml\nresources: { /products: { columns: { nope: x }, hooks: { usecase.beforeCreate: missing } } }", registry));
    assertTrue(error.getMessage().contains("no property 'nope'"), error.getMessage());
    assertTrue(error.getMessage().contains("hook 'missing' is not registered"), error.getMessage());
  }

  /** The application calls the use case itself, and the message follows. */
  @Test
  void sendingMessagesAlone() throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    Registry registry = new Registry(MessageDelegate.aspect(broker))
        .driving("own", (resource, useCases) -> useCases)
        .useCase("own", (resource, driven) -> new Own(resource, Hook.Layer.USECASE, items));
    var woven = weave("/products", "openapi: " + CATALOG + "/openapi.yaml\nasyncapi: " + CATALOG + "/asyncapi.yaml\n"
        + "resources: { /products: { driving: own, usecase: own, send: { create: product.created } } }", registry);
    woven.useCases().call(Operation.CREATE, JSON.createObjectNode().put("name", "Lamp"));
    assertEquals("Lamp", broker.published("product.created").getFirst().path("name").asText());
  }

  @Test
  void crudAlone() throws Exception {
    Registry registry = new Registry(CrudDelegate.aspect())
        .driving("own", (resource, useCases) -> useCases)
        .driven("own", resource -> new Own(resource, Hook.Layer.DRIVEN, items));
    var woven = weave("/products", "openapi: " + CATALOG + "/openapi.yaml\n"
        + "resources: { /products: { driving: own, driven: own } }", registry);
    String id = woven.useCases().call(Operation.CREATE, JSON.createObjectNode().put("name", "Lamp")).path("id").asText();
    assertEquals("Lamp", woven.useCases().call(Operation.READ, id).path("name").asText());
  }

  /** What the tables here cannot keep is no matter of a store of the application's own. */
  @Test
  void anotherStoreMayKeepWhatIsReadOnlyInsideAList() throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: { title: Baskets, version: 1.0.0 }
        paths:
          /baskets:
            post:
              requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } }
              responses: { "201": { description: Created, content: { application/json: { schema: { $ref: "#/components/schemas/Basket" } } } } }
        components:
          schemas:
            Basket:
              type: object
              properties:
                id: { type: string, readOnly: true }
                lines: { type: array, items: { type: object, properties: { sku: { type: string }, weight: { type: number, readOnly: true } } } }
        """);
    Registry registry = new Registry(RestDelegate.aspect(), CrudDelegate.aspect())
        .driven("own", resource -> new Own(resource, Hook.Layer.DRIVEN, items));
    var woven = weave("/baskets", "openapi: openapi.yaml\nresources: { /baskets: { driven: own } }", registry);
    try (Server server = new Server(0, Map.of("/baskets", woven))) {
      Http.Answer made = new Http(server.uri()).send("POST", "/baskets", "{\"lines\":[{\"sku\":\"PEN\",\"weight\":2}]}");
      assertEquals(201, made.status());
      assertEquals("[{\"sku\":\"PEN\",\"weight\":2}]", made.body().path("lines").toString());
    }
  }

  @Test
  void approvalAlone() throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: { title: Holidays, version: 1.0.0 }
        paths:
          /holidays/{id}/approve:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            post: { responses: { "200": { description: Approved, content: { application/json: { schema: { $ref: "#/components/schemas/Holiday" } } } } } }
        components:
          schemas:
            Holiday:
              type: object
              properties:
                id: { type: string, readOnly: true }
                status: { type: string, readOnly: true, enum: [asked, approved], default: asked }
        """);
    items.put("1", JSON.createObjectNode().put("id", "1").put("status", "asked"));
    Registry registry = new Registry(ApprovalDelegate.aspect())
        .driving("own", (resource, useCases) -> useCases)
        .driven("own", resource -> new Own(resource, Hook.Layer.DRIVEN, items));
    var woven = weave("/holidays", "openapi: openapi.yaml\nresources: { /holidays: { driving: own, driven: own, "
        + "state: status, actions: { approve: { from: asked, to: approved } } } }", registry);
    woven.useCases().call(Operation.action("approve"), "1");
    assertEquals("approved", items.get("1").path("status").asText());
  }

  @Test
  void theStoreAlone() throws Exception {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:store-alone;DB_CLOSE_DELAY=-1");
    Registry registry = new Registry(SqlStoreDelegate.aspect(dataSource))
        .driving("own", (resource, useCases) -> useCases)
        .useCase("own", (resource, store) -> store);
    var woven = weave("/products", "openapi: " + CATALOG + "/openapi.yaml\n"
        + "resources: { /products: { driving: own, usecase: own } }", registry);
    woven.useCases().call(Operation.CREATE, JSON.createObjectNode().put("id", "1").put("name", "Lamp"));
    assertEquals("Lamp", woven.useCases().call(Operation.READ, "1").path("name").asText());
  }

  @Test
  void whatIsUsedButMissingIsNamed() {
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(
        Path.of("../../example/library/weave.yaml"), new Registry(RestDelegate.aspect())));
    for (String missing : List.of("use case 'crud' is not registered", "driven adapter 'sql' is not registered",
        "actions need use cases for actions", "receive and send need messages")) {
      assertTrue(error.getMessage().contains(missing), error.getMessage());
    }
  }
}
