package cloud.debraighter.conventional.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Set;

class MemberController {
  private static final String PATH = "/members";
  private static final Set<String> FIELDS = Set.of("id", "name", "email");

  private final MemberService service;

  MemberController(MemberService service) {
    this.service = service;
  }

  void handle(HttpExchange exchange) throws IOException {
    HttpUtil.handle(exchange, () -> {
      String rest = exchange.getRequestURI().getPath().substring(PATH.length());
      String method = exchange.getRequestMethod();
      if (rest.isEmpty()) {
        switch (method) {
          case "GET" -> list(exchange);
          case "POST" -> create(exchange);
          default -> throw HttpUtil.methodNotAllowed(exchange, "GET, POST");
        }
      } else if (rest.startsWith("/") && rest.length() > 1 && rest.indexOf('/', 1) < 0) {
        String id = rest.substring(1);
        switch (method) {
          case "GET" -> HttpUtil.send(exchange, 200, toJson(service.get(id)));
          case "PUT" -> HttpUtil.send(exchange, 200, toJson(service.update(id, fromJson(HttpUtil.readObject(exchange)))));
          case "DELETE" -> {
            service.delete(id);
            HttpUtil.send(exchange, 204, null);
          }
          default -> throw HttpUtil.methodNotAllowed(exchange, "GET, PUT, DELETE");
        }
      } else {
        throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
      }
    });
  }

  private void list(HttpExchange exchange) throws IOException {
    HttpUtil.query(exchange, Set.of());
    ArrayNode members = HttpUtil.JSON.createArrayNode();
    service.list().forEach(member -> members.add(toJson(member)));
    HttpUtil.send(exchange, 200, members);
  }

  private void create(HttpExchange exchange) throws IOException {
    Member created = service.create(fromJson(HttpUtil.readObject(exchange)));
    HttpUtil.send(exchange, 201, toJson(created));
  }

  private static Member fromJson(ObjectNode json) {
    json.fieldNames().forEachRemaining(field -> {
      if (!FIELDS.contains(field)) throw ApiException.badRequest("Unknown field '" + field + "'");
    });
    JsonNode name = json.get("name");
    if (name == null || !name.isTextual() || name.asText().isEmpty() || !HttpUtil.isAtMost(name, 200)) {
      throw ApiException.badRequest("'name' is required and must be a string of 1 to 200 characters");
    }
    JsonNode email = json.get("email");
    if (email != null && (!email.isTextual() || !HttpUtil.isAtMost(email, 254))) {
      throw ApiException.badRequest("'email' must be a string of at most 254 characters");
    }
    return new Member(null, name.asText(), email == null ? null : email.asText());
  }

  private static ObjectNode toJson(Member member) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", member.id());
    json.put("name", member.name());
    if (member.email() != null) json.put("email", member.email());
    return json;
  }
}
