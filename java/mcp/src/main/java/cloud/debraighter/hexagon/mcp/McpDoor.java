package cloud.debraighter.hexagon.mcp;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Door;
import cloud.debraighter.hexagon.Failures;
import cloud.debraighter.hexagon.LongTexts;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Lets an agent use the application, by the Model Context Protocol over HTTP. The version of 2026-07-28 says
 * everything in each request. The versions before it open with a request of their own; they are served
 * too, and nothing is remembered between two requests of theirs either.
 */
public final class McpDoor implements Door {
  public static final String PATH = "/mcp";

  /** Where a client finds out which provider gives it a token for this address, by RFC 9728. */
  private static final String RESOURCE = "/.well-known/oauth-protected-resource" + PATH;

  private static final String MODERN = "2026-07-28";
  /** The latest first, because it is offered to whoever asks for one that nobody knows. */
  private static final List<String> LEGACY = List.of("2025-11-25", "2025-06-18");
  private static final List<String> VERSIONS = List.of(MODERN, LEGACY.get(0), LEGACY.get(1));
  private static final String META = "io.modelcontextprotocol/";

  private static final int CALLS_IN_A_MINUTE = 600;
  /** The tools change only with the application, but what a person may do can change at any time. */
  private static final int KEEP_TOOLS = 60_000;

  // The errors of JSON-RPC, and two of the protocol.
  private static final int NO_JSON = -32700;
  private static final int NO_REQUEST = -32600;
  private static final int NO_METHOD = -32601;
  private static final int WRONG_PARAMETERS = -32602;
  private static final int HEADER_MISMATCH = -32020;
  private static final int UNSUPPORTED_VERSION = -32022;

  private static final ObjectMapper JSON = JsonMapper.builder(LongTexts.factory())
      .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN).build();

  /** Ends a request with an error of the protocol. */
  private static final class Refused extends Exception {
    final int status;
    final ObjectNode error;

    Refused(int status, int code, String message) {
      super(message);
      this.status = status;
      error = JSON.createObjectNode().put("code", code).put("message", message);
    }
  }

  private final Limit limit;
  /** Made at the first request, because only then the whole application is there. */
  private volatile Map<String, Tool> tools;

  McpDoor(LongSupplier clock) {
    limit = new Limit(CALLS_IN_A_MINUTE, clock);
  }

  public static Aspect aspect() {
    return registry -> registry.door(new McpDoor(System::nanoTime));
  }

  @Override
  public Set<String> paths() {
    return Set.of(PATH, RESOURCE);
  }

  @Override
  public Answer answer(Request request, Calls calls) throws IOException {
    if (request.head().path().equals(RESOURCE)) return resource(request.head().method(), calls);
    if (!request.head().method().equals("POST")) return new Answer(405, null, Map.of("Allow", "POST"), null);
    Person person;
    try {
      person = calls.person(request.head());
    } catch (Problem problem) {
      if (problem.status != 401) throw problem;
      boolean given = request.head().headers().containsKey("authorization");
      return answer(401, Map.of("WWW-Authenticate", calls.issuer() == null ? "Bearer"
          : "Bearer " + (given ? "error=\"invalid_token\", " : "") + "resource_metadata=\"" + calls.address() + RESOURCE + "\""),
          JSON.createObjectNode().put("status", 401).put("detail", problem.getMessage()));
    }
    JsonNode id = null;
    try {
      ObjectNode message = message(request.body());
      id = message.get("id");
      String version = version(request.head().headers(), message);
      if (id == null) return new Answer(202, null, Map.of(), null); // nobody waits for an answer
      return answer(200, Map.of(), reply(id).set("result", result(message, version, calls, person)));
    } catch (Refused refused) {
      Map<String, String> headers = new HashMap<>();
      if (refused.status == 429) headers.put("Retry-After", refused.error.path("data").path("retryAfter").asText());
      return answer(refused.status, headers, reply(id).set("error", refused.error));
    }
  }

  private static Answer resource(String method, Calls calls) throws IOException {
    if (calls.issuer() == null) throw new Problem(404, "Not found");
    if (!method.equals("GET")) return new Answer(405, null, Map.of("Allow", "GET"), null);
    ObjectNode resource = JSON.createObjectNode().put("resource", calls.address() + PATH);
    resource.putArray("authorization_servers").add(calls.issuer());
    resource.putArray("bearer_methods_supported").add("header");
    return answer(200, Map.of(), resource);
  }

  private static ObjectNode reply(JsonNode id) {
    ObjectNode reply = JSON.createObjectNode().put("jsonrpc", "2.0");
    if (id != null) reply.set("id", id);
    return reply;
  }

  private static Answer answer(int status, Map<String, String> more, JsonNode body) throws IOException {
    Map<String, String> headers = new HashMap<>(more);
    headers.put("Cache-Control", "no-store"); // the next one who asks may be somebody else
    return new Answer(status, "application/json", headers, JSON.writeValueAsBytes(body));
  }

  // What a request says about itself.

  /**
   * The request of a body. As for REST, bytes that are no UTF-8 are no JSON, also those that Jackson would take as
   * UTF-16 or UTF-32, and so is a number whose exponent no int holds.
   */
  private static ObjectNode message(byte[] body) throws Refused, IOException {
    JsonNode read;
    try {
      StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body));
      read = JSON.readTree(body);
    } catch (CharacterCodingException | JsonProcessingException | NumberFormatException e) {
      throw new Refused(400, NO_JSON, "The body is not valid JSON");
    }
    if (!(read instanceof ObjectNode message) || !message.path("jsonrpc").asText().equals("2.0") || !message.path("method").isTextual()
        || message.has("id") && !message.get("id").isTextual() && !message.get("id").isIntegralNumber()
        || message.has("params") && !message.get("params").isObject()) {
      throw new Refused(400, NO_REQUEST, "The body must be one request or notification of JSON-RPC 2.0");
    }
    return message;
  }

  /** The version that the request speaks. What stands in the headers and in the body has to be the same. */
  private static String version(Map<String, String> headers, ObjectNode message) throws Refused {
    String header = headers.get("mcp-protocol-version");
    JsonNode meta = message.path("params").path("_meta");
    String said = meta.path(META + "protocolVersion").isTextual() ? meta.get(META + "protocolVersion").asText() : null;
    if (said != null && header != null && !said.equals(header)) {
      throw new Refused(400, HEADER_MISMATCH, "The header MCP-Protocol-Version and the request name different versions");
    }
    String version = said != null ? said : header != null ? header : LEGACY.getLast();
    if (!VERSIONS.contains(version)) {
      Refused refused = new Refused(400, UNSUPPORTED_VERSION, "This version of the protocol is not supported");
      ArrayNode supported = refused.error.putObject("data").put("requested", version).putArray("supported");
      VERSIONS.forEach(supported::add);
      throw refused;
    }
    // The protocol defines no headers for a notification.
    if (!version.equals(MODERN) || !message.has("id")) return version;

    if (said == null || !meta.path(META + "clientCapabilities").isObject()) {
      throw new Refused(400, WRONG_PARAMETERS, "The request has to name its version and the capabilities of the client in _meta");
    }
    if (header == null) throw new Refused(400, HEADER_MISMATCH, "The header MCP-Protocol-Version is missing");
    String method = message.get("method").asText();
    if (!method.equals(headers.get("mcp-method"))) {
      throw new Refused(400, HEADER_MISMATCH, "The header Mcp-Method must name the method of the request");
    }
    if (method.equals("tools/call") && !message.path("params").path("name").asText().equals(decoded(headers.get("mcp-name")))) {
      throw new Refused(400, HEADER_MISMATCH, "The header Mcp-Name must name the tool of the request");
    }
    return version;
  }

  private static String decoded(String header) {
    if (header == null || !header.startsWith("=?base64?") || !header.endsWith("?=") || header.length() < 11) return header;
    try {
      return new String(Base64.getDecoder().decode(header.substring(9, header.length() - 2)), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  // What it asks for.

  private ObjectNode result(ObjectNode message, String version, Calls calls, Person person) throws Refused, IOException {
    boolean modern = version.equals(MODERN);
    JsonNode parameters = message.path("params");
    ObjectNode result = switch (message.get("method").asText()) {
      case "tools/list" -> list(parameters, modern, calls, person);
      case "tools/call" -> call(parameters, calls, person);
      case "server/discover" -> modern ? discover() : null;
      case "initialize" -> modern ? null : initialize(parameters);
      case "ping" -> modern ? null : JSON.createObjectNode();
      default -> null;
    };
    if (result == null) throw new Refused(modern ? 404 : 200, NO_METHOD, "There is no such method");
    if (modern) {
      result.put("resultType", "complete");
      result.putObject("_meta").set(META + "serverInfo", server());
    }
    return result;
  }

  private static ObjectNode server() {
    return JSON.createObjectNode().put("name", "declarative-hexagon").put("version", "0.2.10");
  }

  private static ObjectNode capable(ObjectNode result) {
    result.putObject("capabilities").putObject("tools");
    return result;
  }

  private static ObjectNode discover() {
    ObjectNode result = capable(JSON.createObjectNode());
    ArrayNode versions = result.putArray("supportedVersions");
    VERSIONS.forEach(versions::add);
    return result.put("ttlMs", KEEP_TOOLS).put("cacheScope", "private");
  }

  private static ObjectNode initialize(JsonNode parameters) {
    String asked = parameters.path("protocolVersion").asText();
    ObjectNode result = capable(JSON.createObjectNode().put("protocolVersion", LEGACY.contains(asked) ? asked : LEGACY.getFirst()));
    result.set("serverInfo", server());
    return result;
  }

  private Map<String, Tool> tools(Calls calls) {
    if (tools == null) tools = Tools.of(calls.offers());
    return tools;
  }

  /** Only what this person may do, so that nobody is led to try what would be refused. */
  private ObjectNode list(JsonNode parameters, boolean modern, Calls calls, Person person) throws Refused {
    if (parameters.hasNonNull("cursor")) throw new Refused(200, WRONG_PARAMETERS, "The list of tools has one page");
    ObjectNode result = JSON.createObjectNode();
    ArrayNode shown = result.putArray("tools");
    tools(calls).values().stream().filter(tool -> tool.offer.resource().access(tool.offer.operation()).allows(person))
        .forEach(tool -> shown.add(tool.shown));
    return modern ? result.put("ttlMs", KEEP_TOOLS).put("cacheScope", "private") : result;
  }

  private ObjectNode call(JsonNode parameters, Calls calls, Person person) throws Refused, IOException {
    long wait = limit.wait(person == null ? "" : Objects.toString(person.id(), ""));
    if (wait > 0) {
      Refused refused = new Refused(429, NO_REQUEST, "Too many calls. Wait for " + wait + " seconds");
      refused.error.putObject("data").put("retryAfter", wait);
      throw refused;
    }
    Tool tool = tools(calls).get(parameters.path("name").asText());
    if (tool == null) throw new Refused(200, WRONG_PARAMETERS, "Unknown tool: " + parameters.path("name").asText());
    JsonNode given = parameters.path("arguments");
    if (!given.isMissingNode() && !given.isObject()) throw new Refused(200, WRONG_PARAMETERS, "The arguments must be an object");
    try {
      return said(false, answered(tool.call(calls, given instanceof ObjectNode object ? object : JSON.createObjectNode(), person)));
    } catch (Problem problem) {
      ObjectNode body = JSON.createObjectNode().put("status", problem.status).put("detail", problem.getMessage());
      if (!problem.errors.isEmpty()) {
        ArrayNode errors = body.putArray("errors");
        problem.errors.forEach(error -> {
          ObjectNode one = errors.addObject().put("property", error.property()).put("message", error.message());
          if (error.at() != null) one.put("at", error.at());
        });
      }
      return said(true, body);
    } catch (RuntimeException e) {
      Failures.report(e); // the details are for the operator, not for the caller
      return said(true, JSON.createObjectNode().put("status", 500).put("detail", "Internal error"));
    }
  }

  private static ObjectNode answered(Outcome outcome) {
    ObjectNode body = JSON.createObjectNode();
    if (outcome.items() != null) {
      body.set("items", outcome.items());
      return outcome.total() == null ? body : body.put("total", outcome.total());
    }
    if (outcome.item() == null) return body.put("done", true);
    body.set("item", outcome.item());
    return outcome.version() == null ? body : body.put("version", outcome.version());
  }

  /** Twice the same, because a client passes on one or the other. */
  private static ObjectNode said(boolean refused, ObjectNode body) throws IOException {
    ObjectNode result = JSON.createObjectNode();
    result.putArray("content").addObject().put("type", "text").put("text", JSON.writeValueAsString(body));
    result.set("structuredContent", body);
    return result.put("isError", refused);
  }
}
