package cloud.debraighter.conventional.masterdata.warehouse;

import cloud.debraighter.conventional.library.ApiException;
import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Set;

/** The copy can be read. It changes only through messages. */
class ProductController {
  private static final String PATH = "/products";

  private final ProductRepository repository;

  ProductController(ProductRepository repository) {
    this.repository = repository;
  }

  void handle(HttpExchange exchange) throws IOException {
    HttpUtil.handle(exchange, () -> {
      String rest = exchange.getRequestURI().getPath().substring(PATH.length());
      if (rest.isEmpty()) {
        if (!exchange.getRequestMethod().equals("GET")) throw HttpUtil.methodNotAllowed(exchange, "GET");
        HttpUtil.query(exchange, Set.of());
        ArrayNode products = HttpUtil.JSON.createArrayNode();
        repository.findAll().forEach(product -> products.add(ProductJson.toJson(product)));
        HttpUtil.send(exchange, 200, products);
      } else if (rest.startsWith("/") && rest.length() > 1 && rest.indexOf('/', 1) < 0) {
        if (!exchange.getRequestMethod().equals("GET")) throw HttpUtil.methodNotAllowed(exchange, "GET");
        String id = rest.substring(1);
        HttpUtil.send(exchange, 200, ProductJson.toJson(
            repository.findById(id).orElseThrow(() -> ApiException.notFound(id))));
      } else {
        throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
      }
    });
  }
}
