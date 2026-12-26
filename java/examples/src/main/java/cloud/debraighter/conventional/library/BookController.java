package cloud.debraighter.conventional.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Map;
import java.util.Set;

class BookController {
  private static final String PATH = "/books";
  private static final Set<String> FIELDS = Set.of("id", "title", "author", "year");

  private final BookService service;

  BookController(BookService service) {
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
    Map<String, String> query = HttpUtil.query(exchange, Set.of("q", "limit", "offset"));
    String text = query.get("q");
    if (text != null && text.isEmpty()) throw ApiException.badRequest("'q' must not be empty");
    long limit = number(query, "limit", 20);
    long offset = number(query, "offset", 0);
    if (limit < 1 || limit > 100) throw ApiException.badRequest("'limit' must be between 1 and 100");
    if (offset < 0) throw ApiException.badRequest("'offset' must not be negative");

    ArrayNode books = HttpUtil.JSON.createArrayNode();
    service.list(text, limit, offset).forEach(book -> books.add(toJson(book)));
    exchange.getResponseHeaders().set("X-Total-Count", String.valueOf(service.count(text)));
    HttpUtil.send(exchange, 200, books);
  }

  private void create(HttpExchange exchange) throws IOException {
    Book created = service.create(fromJson(HttpUtil.readObject(exchange)));
    HttpUtil.send(exchange, 201, toJson(created));
  }

  private static long number(Map<String, String> query, String name, long fallback) {
    if (!query.containsKey(name)) return fallback;
    try {
      return Long.parseLong(query.get(name));
    } catch (NumberFormatException e) {
      throw ApiException.badRequest("'" + name + "' must be an integer");
    }
  }

  private static Book fromJson(ObjectNode json) {
    json.fieldNames().forEachRemaining(field -> {
      if (!FIELDS.contains(field)) throw ApiException.badRequest("Unknown field '" + field + "'");
    });
    JsonNode title = json.get("title");
    if (title == null || !title.isTextual() || title.asText().isEmpty() || !HttpUtil.isAtMost(title, 200)) {
      throw ApiException.badRequest("'title' is required and must be a string of 1 to 200 characters");
    }
    JsonNode author = json.get("author");
    if (author != null && (!author.isTextual() || !HttpUtil.isAtMost(author, 200))) {
      throw ApiException.badRequest("'author' must be a string of at most 200 characters");
    }
    JsonNode year = json.get("year");
    if (year != null && !HttpUtil.isIntegerBetween(year, 0, 9999)) {
      throw ApiException.badRequest("'year' must be an integer between 0 and 9999");
    }
    return new Book(null, title.asText(), author == null ? null : author.asText(), year == null ? null : year.decimalValue().longValueExact());
  }

  private static ObjectNode toJson(Book book) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", book.id());
    json.put("title", book.title());
    if (book.author() != null) json.put("author", book.author());
    if (book.year() != null) json.put("year", book.year());
    return json;
  }
}
