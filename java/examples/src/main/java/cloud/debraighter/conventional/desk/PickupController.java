package cloud.debraighter.conventional.desk;

import cloud.debraighter.conventional.library.ApiException;
import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Map;
import java.util.Set;

class PickupController {
  private static final String PATH = "/pickups";

  private final PickupService service;

  PickupController(PickupService service) {
    this.service = service;
  }

  void handle(HttpExchange exchange) throws IOException {
    HttpUtil.handle(exchange, () -> {
      String[] parts = exchange.getRequestURI().getPath().substring(PATH.length()).split("/", -1);
      String method = exchange.getRequestMethod();
      if (parts.length == 1 && parts[0].isEmpty()) {
        if (!method.equals("GET")) throw HttpUtil.methodNotAllowed(exchange, "GET");
        list(exchange);
      } else if (parts.length == 2 && parts[0].isEmpty() && !parts[1].isEmpty()) {
        if (!method.equals("GET")) throw HttpUtil.methodNotAllowed(exchange, "GET");
        HttpUtil.send(exchange, 200, PickupJson.toJson(service.get(parts[1])));
      } else if (parts.length == 3 && parts[0].isEmpty() && !parts[1].isEmpty()) {
        action(exchange, parts[1], parts[2]);
      } else {
        throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
      }
    });
  }

  private void action(HttpExchange exchange, String id, String action) throws IOException {
    if (!Set.of("collect", "return").contains(action)) {
      throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
    }
    if (!exchange.getRequestMethod().equals("POST")) throw HttpUtil.methodNotAllowed(exchange, "POST");
    Pickup pickup = action.equals("collect") ? service.collect(id) : service.giveBack(id);
    HttpUtil.send(exchange, 200, PickupJson.toJson(pickup));
  }

  private void list(HttpExchange exchange) throws IOException {
    Map<String, String> query = HttpUtil.query(exchange, Set.of("status"));
    PickupStatus status = null;
    if (query.containsKey("status")) {
      status = PickupStatus.of(query.get("status"))
          .orElseThrow(() -> ApiException.badRequest("'status' is not one of the states of a pickup"));
    }
    ArrayNode pickups = HttpUtil.JSON.createArrayNode();
    service.list(status).forEach(pickup -> pickups.add(PickupJson.toJson(pickup)));
    HttpUtil.send(exchange, 200, pickups);
  }
}
