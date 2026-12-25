package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An agent in the version of 2026-07-28, as far as the tests need one.
 *
 * @param authorization in whose name it acts, or null
 */
record Mcp(McpWire wire, String authorization) {
  static final ObjectMapper JSON = new ObjectMapper();
  static final String MODERN = "2026-07-28";
  static final String META = "io.modelcontextprotocol/";
  static final String PATH = "/mcp";

  /** @param body null if there is none */
  record Answer(int status, Map<String, String> headers, JsonNode body) {}

  /** The same application for another person. */
  Mcp as(String person) {
    return new Mcp(wire, wire.bearer(person));
  }

  /** A right request, which a test may spoil. */
  static ObjectNode message(String method, ObjectNode parameters) {
    ObjectNode message = JSON.createObjectNode().put("jsonrpc", "2.0").put("id", 1).put("method", method);
    message.set("params", parameters);
    ObjectNode meta = parameters.putObject("_meta").put(META + "protocolVersion", MODERN);
    meta.putObject(META + "clientCapabilities");
    return message;
  }

  Map<String, String> headers(ObjectNode message) {
    Map<String, String> headers = new HashMap<>(Map.of("host", "localhost:8080", "content-type", "application/json",
        "mcp-protocol-version", MODERN, "mcp-method", message.path("method").asText()));
    if (message.path("params").has("name")) headers.put("mcp-name", message.path("params").get("name").asText());
    if (authorization != null) headers.put("authorization", authorization);
    return headers;
  }

  Answer send(String method, Map<String, String> headers, String body) throws IOException {
    McpWire.Answer answer = wire.send(method, PATH, headers, body.getBytes(StandardCharsets.UTF_8));
    return new Answer(answer.status(), answer.headers(), answer.body() == null ? null : JSON.readTree(answer.body()));
  }

  Answer send(ObjectNode message) throws IOException {
    return send("POST", headers(message), message.toString());
  }

  /** What this person is offered, by name. */
  Map<String, JsonNode> tools() throws IOException {
    Map<String, JsonNode> tools = new LinkedHashMap<>();
    send(message("tools/list", JSON.createObjectNode())).body().path("result").path("tools").forEach(tool -> tools.put(tool.get("name").asText(), tool));
    return tools;
  }

  Answer ask(String tool, ObjectNode arguments) throws IOException {
    ObjectNode parameters = JSON.createObjectNode().put("name", tool);
    parameters.set("arguments", arguments);
    return send(message("tools/call", parameters));
  }

  /** The result of a tool that is there. */
  JsonNode call(String tool, ObjectNode arguments) throws IOException {
    Answer answer = ask(tool, arguments);
    if (answer.body() == null || !answer.body().has("result")) throw new AssertionError(tool + ": " + answer);
    return answer.body().get("result");
  }

  /** Sends the arguments letter by letter, since reading a number here could turn it into another one. */
  JsonNode callAsWritten(String tool, String arguments) throws IOException {
    ObjectNode parameters = JSON.createObjectNode().put("name", tool).put("arguments", "HERE");
    ObjectNode message = message("tools/call", parameters);
    return send("POST", headers(message), message.toString().replace("\"HERE\"", arguments)).body().path("result");
  }

  JsonNode call(String tool, String arguments) throws IOException {
    return call(tool, (ObjectNode) JSON.readTree(arguments));
  }
}
