package cloud.debraighter.conventional.library;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Map;
import java.util.Set;

class LoanController {
  private static final String PATH = "/loans";

  private final LoanService service;

  LoanController(LoanService service) {
    this.service = service;
  }

  void handle(HttpExchange exchange) throws IOException {
    HttpUtil.handle(exchange, () -> {
      String[] parts = exchange.getRequestURI().getPath().substring(PATH.length()).split("/", -1);
      String method = exchange.getRequestMethod();
      if (parts.length == 1 && parts[0].isEmpty()) {
        switch (method) {
          case "GET" -> list(exchange);
          case "POST" -> create(exchange);
          default -> throw HttpUtil.methodNotAllowed(exchange, "GET, POST");
        }
      } else if (parts.length == 2 && parts[0].isEmpty() && !parts[1].isEmpty()) {
        if (!method.equals("GET")) throw HttpUtil.methodNotAllowed(exchange, "GET");
        HttpUtil.send(exchange, 200, LoanJson.toJson(service.get(parts[1])));
      } else if (parts.length == 3 && parts[0].isEmpty() && !parts[1].isEmpty()) {
        action(exchange, parts[1], parts[2]);
      } else {
        throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
      }
    });
  }

  private void action(HttpExchange exchange, String id, String action) throws IOException {
    if (!Set.of("approve", "reject", "return").contains(action)) {
      throw new ApiException(404, "No resource at " + exchange.getRequestURI().getPath());
    }
    if (!exchange.getRequestMethod().equals("POST")) throw HttpUtil.methodNotAllowed(exchange, "POST");
    Loan loan = switch (action) {
      case "approve" -> service.approve(id);
      case "reject" -> service.reject(id);
      default -> service.giveBack(id);
    };
    HttpUtil.send(exchange, 200, LoanJson.toJson(loan));
  }

  private void list(HttpExchange exchange) throws IOException {
    Map<String, String> query = HttpUtil.query(exchange, Set.of("status"));
    LoanStatus status = null;
    if (query.containsKey("status")) {
      status = LoanStatus.of(query.get("status"))
          .orElseThrow(() -> ApiException.badRequest("'status' is not one of the states of a loan"));
    }
    ArrayNode loans = HttpUtil.JSON.createArrayNode();
    service.list(status).forEach(loan -> loans.add(LoanJson.toJson(loan)));
    HttpUtil.send(exchange, 200, loans);
  }

  private void create(HttpExchange exchange) throws IOException {
    Loan requested = service.request(LoanJson.fromJson(HttpUtil.readObject(exchange)));
    HttpUtil.send(exchange, 201, LoanJson.toJson(requested));
  }
}
