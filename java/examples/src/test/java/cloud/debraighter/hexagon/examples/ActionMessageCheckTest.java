package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.start.Start;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An action whose message would break its channel stores nothing (issue 105). The shared cases of
 * conformance/messages ask this of create, update and delete; the Node.js build has no actions yet, so this one
 * is asked here until it has.
 */
class ActionMessageCheckTest {
  private static final String OPENAPI = """
      openapi: 3.1.0
      info: { title: Tickets, version: 1.0.0 }
      paths:
        /tickets:
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Ticket" } } } }
            responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Ticket" } } } } }
        /tickets/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Ticket" } } } } } }
        /tickets/{id}/approve:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          post: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Ticket" } } } } } }
      components:
        schemas:
          Ticket:
            type: object
            required: [id, title, status]
            properties:
              id: { type: string, readOnly: true }
              title: { type: string, minLength: 1 }
              reviewer: { type: string }
              status: { type: string, readOnly: true, enum: [open, approved], default: open }
      """;
  private static final String ASYNCAPI = """
      asyncapi: 3.0.0
      info: { title: Tickets, version: 1.0.0 }
      channels:
        approved:
          address: ticket.approved
          messages:
            approved: { payload: { type: object, required: [id, reviewer], properties: { id: { type: string }, reviewer: { type: string } } } }
      operations:
        sendApproved: { action: send, channel: { $ref: "#/channels/approved" } }
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      asyncapi: asyncapi.yaml
      resources:
        /tickets:
          state: status
          actions:
            approve: { from: open, to: approved }
          send:
            approve: ticket.approved
      """;

  @TempDir Path directory;

  @Test
  void anActionWhoseMessageWouldBreakItsChannelStoresNothing() throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), OPENAPI);
    Files.writeString(directory.resolve("asyncapi.yaml"), ASYNCAPI);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), WEAVE);
    InMemoryBroker broker = new InMemoryBroker();
    try (var server = Start.start(weave, 0, UUID.randomUUID().toString(), broker)) {
      HttpResponse<String> created = send(server.uri(), "POST", "/tickets", "{\"title\":\"Lamp\"}");
      assertEquals(201, created.statusCode(), created.body());
      String id = created.body().replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

      HttpResponse<String> approved = send(server.uri(), "POST", "/tickets/" + id + "/approve", null);
      assertEquals(400, approved.statusCode(), approved.body());
      HttpResponse<String> read = send(server.uri(), "GET", "/tickets/" + id, null);
      assertTrue(read.body().contains("\"status\":\"open\""), read.body());
      assertEquals(0, broker.published("ticket.approved").size());
    }
  }

  private static HttpResponse<String> send(URI uri, String method, String path, String body) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(uri.resolve(path)).header("Content-Type", "application/json")
        .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body)).build();
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request, BodyHandlers.ofString());
    }
  }
}
