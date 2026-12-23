package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ManagedOutputRuntimeTest {
  @TempDir Path directory;

  @Test
  void unboundUpdatesAndActionsPreserveManagedValues() throws Exception {
    AtomicBoolean tamper = new AtomicBoolean(true);
    AtomicBoolean concurrentWrite = new AtomicBoolean(false);
    AtomicReference<Part> useCases = new AtomicReference<>();
    Part service = weave(false, registry -> registry.hook("mutate", ObjectNode.class, ObjectNode.class, call -> {
      if (tamper.get()) call.input().put("total", 999);
      if (concurrentWrite.compareAndSet(true, false)) {
        useCases.get().call(Operation.UPDATE, proposal("Concurrent", 9));
      }
    }));
    useCases.set(service);

    assertEquals(409, assertThrows(Problem.class,
        () -> service.call(Operation.CREATE, proposal("First", 5))).status);
    assertEquals(404, assertThrows(Problem.class, () -> service.call(Operation.READ, "1")).status);

    tamper.set(false);
    ObjectNode created = service.call(Operation.CREATE, proposal("First", 5));
    assertEquals(10, created.path("total").longValue());
    assertEquals("asked", created.path("status").asText());
    ObjectNode updated = service.call(Operation.UPDATE, proposal("Second", 7));
    assertEquals("Second", updated.path("title").asText());
    assertEquals(10, updated.path("total").longValue());

    tamper.set(true);
    assertEquals(409, assertThrows(Problem.class,
        () -> service.call(Operation.action("approve"), "1")).status);
    assertEquals(updated, service.call(Operation.READ, "1"));

    tamper.set(false);
    concurrentWrite.set(true);
    assertEquals(409, assertThrows(Problem.class,
        () -> service.call(Operation.action("approve"), "1")).status);
    ObjectNode retained = service.call(Operation.READ, "1");
    assertEquals("Concurrent", retained.path("title").asText());
    assertEquals("asked", retained.path("status").asText());
    assertEquals(10, retained.path("total").longValue());

    ObjectNode approved = service.call(Operation.action("approve"), "1");
    assertEquals("approved", approved.path("status").asText());
    assertEquals(10, approved.path("total").longValue());
    assertEquals(approved, service.call(Operation.READ, "1"));
  }

  @Test
  void optionalOutputsCannotBeSuppliedByTheCaller() throws Exception {
    Part service = weave(true, registry -> registry.hook("mutate", ObjectNode.class, ObjectNode.class, call -> {}));
    ObjectNode created = service.call(Operation.CREATE, proposal("First", 5).put("note", "forged"));
    assertEquals(10, created.path("total").longValue());
    assertFalse(created.has("note"));
    assertFalse(service.call(Operation.READ, "1").has("note"));

    ObjectNode updated = service.call(Operation.UPDATE, proposal("Agreed", 7).put("note", "forged"));
    assertEquals("Agreed", updated.path("note").asText());
    assertEquals(10, updated.path("total").longValue());
    assertEquals(updated, service.call(Operation.READ, "1"));
  }

  @Test
  void anActionStoresItsInputAndKeepsManagedValues() throws Exception {
    Path weave = withInput("note");
    Part service = weave(weave, registry -> registry.hook("mutate", ObjectNode.class, ObjectNode.class, call -> {}));
    service.call(Operation.CREATE, proposal("First", 5));
    Call<String, ObjectNode> approval = Call.of(Operation.action("approve"), "1");
    service.handle(approval.arguments(JsonNodeFactory.instance.objectNode().put("reason", "Agreed")));
    ObjectNode approved = approval.output();
    assertEquals("Agreed", approved.path("note").asText());
    assertEquals("approved", approved.path("status").asText());
    assertEquals(10, approved.path("total").longValue());
    assertEquals(approved, service.call(Operation.READ, "1"));
  }

  @Test
  void anActionCannotSetWhatARuleManages() throws Exception {
    Path weave = withInput("total");
    var error = assertThrows(IllegalArgumentException.class,
        () -> weave(weave, registry -> registry.hook("mutate", ObjectNode.class, ObjectNode.class, call -> {})));
    assertTrue(error.getMessage().contains("'total' already gets its value from the rule 'calculate'"), error.getMessage());
  }

  /** The action takes a reason and writes it to the given property. */
  private Path withInput(String target) throws Exception {
    Path weave = fixture(directory, false);
    String type = target.equals("total") ? "integer" : "string";
    Path contract = directory.resolve("openapi.yaml");
    Files.writeString(contract, Files.readString(contract).replace("""
        /{id}/approve:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            post:
        """, """
        /{id}/approve:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            post:
              requestBody:
                required: true
                content:
                  application/json:
                    schema: { type: object, required: [reason], properties: { reason: { type: %s } } }
        """.formatted(type)));
    return Files.writeString(weave, Files.readString(weave)
        .replace("to: approved }", "to: approved, set: { " + target + ": reason } }"));
  }

  private static ObjectNode proposal(String title, int amount) {
    return JsonNodeFactory.instance.objectNode()
        .put("id", "1").put("title", title).put("amount", (long) amount).put("total", 999);
  }

  private Part weave(boolean optionalOutput, Aspect hook) throws Exception {
    return weave(fixture(directory, optionalOutput), hook);
  }

  private static Part weave(Path weave, Aspect hook) throws Exception {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:managed-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    Registry registry = new Registry(CrudDelegate.aspect(), ApprovalDelegate.aspect(), SqlStoreDelegate.aspect(dataSource), hook)
        .driving("own", (resource, useCases) -> useCases);
    return Weaver.weave(weave, registry).get("/items").useCases();
  }

  static Path fixture(Path directory, boolean optionalOutput) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: { title: Managed values, version: 1.0.0 }
        paths:
          /items:
            post:
              requestBody: { $ref: "#/components/requestBodies/Item" }
              responses:
                "201": { $ref: "#/components/responses/Item" }
          /items/{id}:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            get:
              responses:
                "200": { $ref: "#/components/responses/Item" }
            put:
              requestBody: { $ref: "#/components/requestBodies/Item" }
              responses:
                "200": { $ref: "#/components/responses/Item" }
          /items/{id}/approve:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            post:
              responses:
                "200": { $ref: "#/components/responses/Item" }
        components:
          requestBodies:
            Item:
              required: true
              content:
                application/json:
                  schema: { $ref: "#/components/schemas/Item" }
          responses:
            Item:
              description: The item
              content:
                application/json:
                  schema: { $ref: "#/components/schemas/Item" }
          schemas:
            Item:
              type: object
              required: [id, amount, title, status, total]
              properties:
                id: { type: string, readOnly: true }
                amount: { type: integer }
                title: { type: string }
                status: { type: string, readOnly: true, enum: [asked, approved], default: asked }
                total: { type: integer, readOnly: true }
                note: { type: string, readOnly: true }
        """);
    Files.writeString(directory.resolve("rules.yaml"), """
        calculate:
          inputs: {amount: integer}
          returns: integer
          result: amount * 2
        annotate:
          inputs: {title: string}
          returns: string
          result: title
        """);
    String weave = """
        openapi: openapi.yaml
        rules: rules.yaml
        resources:
          /items:
            driving: own
            state: status
            actions: { approve: { from: asked, to: approved } }
            hooks:
              driven.beforeCreate: mutate
              driven.beforeUpdate: mutate
              usecase.beforeCreate: calculate
        """;
    if (optionalOutput) weave += "      usecase.beforeUpdate: annotate\n";
    weave += """
            ruleBindings:
              calculate:
                rule: calculate
                inputs: {amount: proposed.amount}
                store: {total: "$"}
        """;
    if (optionalOutput) weave += """
              annotate:
                rule: annotate
                inputs: {title: proposed.title}
                store: {note: "$"}
        """;
    return Files.writeString(directory.resolve("weave.yaml"), weave);
  }
}
