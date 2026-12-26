package cloud.debraighter.conventional.library;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** What all controllers share. */
public final class HttpUtil {
  public static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);

  @FunctionalInterface
  public interface Handler {
    void handle() throws IOException;
  }

  private HttpUtil() {}

  public static void handle(HttpExchange exchange, Handler handler) throws IOException {
    try (exchange) {
      try {
        handler.handle();
      } catch (ApiException e) {
        sendProblem(exchange, e.status, e.getMessage());
      } catch (RuntimeException e) {
        e.printStackTrace();
        sendProblem(exchange, 500, "Internal error");
      }
    }
  }

  public static ObjectNode readObject(HttpExchange exchange) throws IOException {
    try {
      if (JSON.readTree(exchange.getRequestBody()) instanceof ObjectNode object) return object;
      throw ApiException.badRequest("The request body must be a JSON object");
    } catch (JsonProcessingException e) {
      throw ApiException.badRequest("The request body is not valid JSON");
    }
  }

  public static Map<String, String> query(HttpExchange exchange, Set<String> allowed) {
    Map<String, String> query = new HashMap<>();
    String raw = exchange.getRequestURI().getRawQuery();
    if (raw == null) return query;
    for (String pair : raw.split("&")) {
      if (pair.isEmpty()) continue;
      String[] parts = pair.split("=", 2);
      String name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
      if (!allowed.contains(name)) throw ApiException.badRequest("Unknown query parameter '" + name + "'");
      if (query.containsKey(name)) throw ApiException.badRequest("'" + name + "' is given more than once");
      query.put(name, parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
    }
    return query;
  }

  /** Whether a text is at most this long, counted in code points as the contract counts it, not in UTF-16 units. */
  public static boolean isAtMost(JsonNode text, int longest) {
    return text.asText().codePointCount(0, text.asText().length()) <= longest;
  }

  /** Whether the JSON value is an integer in the sense of the contract: 3 and 3.0 are, 3.5 is not. */
  public static boolean isIntegerBetween(JsonNode value, long minimum, long maximum) {
    if (value == null || !value.isNumber()) return false;
    try {
      long number = value.decimalValue().longValueExact();
      return number >= minimum && number <= maximum;
    } catch (ArithmeticException e) {
      return false;
    }
  }

  public static ApiException methodNotAllowed(HttpExchange exchange, String allowed) {
    exchange.getResponseHeaders().set("Allow", allowed);
    return new ApiException(405, exchange.getRequestMethod() + " is not offered here");
  }

  public static void send(HttpExchange exchange, int status, JsonNode body) throws IOException {
    send(exchange, status, "application/json", body);
  }

  private static void sendProblem(HttpExchange exchange, int status, String detail) throws IOException {
    send(exchange, status, "application/problem+json",
        JSON.createObjectNode().put("status", status).put("detail", detail));
  }

  private static void send(HttpExchange exchange, int status, String type, JsonNode body) throws IOException {
    if (body == null) {
      exchange.sendResponseHeaders(status, -1);
      return;
    }
    byte[] bytes = JSON.writeValueAsBytes(body);
    exchange.getResponseHeaders().set("Content-Type", type);
    exchange.sendResponseHeaders(status, bytes.length);
    exchange.getResponseBody().write(bytes);
  }
}
