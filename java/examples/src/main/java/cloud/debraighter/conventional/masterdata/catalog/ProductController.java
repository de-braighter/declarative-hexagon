package cloud.debraighter.conventional.masterdata.catalog;

import cloud.debraighter.conventional.library.ApiException;
import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Set;

class ProductController {
  private static final String PATH = "/products";
  private static final Set<String> FIELDS = Set.of("id", "name", "sku");

  private final ProductService service;

  ProductController(ProductService service) {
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
          case "GET" -> HttpUtil.send(exchange, 200, ProductJson.toJson(service.get(id)));
          case "PUT" -> HttpUtil.send(exchange, 200, ProductJson.toJson(service.update(id, fromJson(HttpUtil.readObject(exchange)))));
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
    ArrayNode products = HttpUtil.JSON.createArrayNode();
    service.list().forEach(product -> products.add(ProductJson.toJson(product)));
    HttpUtil.send(exchange, 200, products);
  }

  private void create(HttpExchange exchange) throws IOException {
    Product created = service.create(fromJson(HttpUtil.readObject(exchange)));
    HttpUtil.send(exchange, 201, ProductJson.toJson(created));
  }

  private static Product fromJson(ObjectNode json) {
    json.fieldNames().forEachRemaining(field -> {
      if (!FIELDS.contains(field)) throw ApiException.badRequest("Unknown field '" + field + "'");
    });
    JsonNode name = json.get("name");
    if (name == null || !name.isTextual() || name.asText().isEmpty() || !HttpUtil.isAtMost(name, 200)) {
      throw ApiException.badRequest("'name' is required and must be a string of 1 to 200 characters");
    }
    JsonNode sku = json.get("sku");
    if (sku != null && (!sku.isTextual() || !HttpUtil.isAtMost(sku, 64))) {
      throw ApiException.badRequest("'sku' must be a string of at most 64 characters");
    }
    return new Product(null, name.asText(), sku == null ? null : sku.asText());
  }

}
