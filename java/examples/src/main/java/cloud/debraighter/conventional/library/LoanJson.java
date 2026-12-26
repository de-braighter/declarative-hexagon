package cloud.debraighter.conventional.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;

/** Loans as JSON, for the controller and for the events. */
final class LoanJson {
  private static final Set<String> FIELDS = Set.of("id", "bookId", "memberId", "days", "status");

  private LoanJson() {}

  static Loan fromJson(ObjectNode json) {
    json.fieldNames().forEachRemaining(field -> {
      if (!FIELDS.contains(field)) throw ApiException.badRequest("Unknown field '" + field + "'");
    });
    JsonNode days = json.get("days");
    if (!HttpUtil.isIntegerBetween(days, 1, 3650)) {
      throw ApiException.badRequest("'days' is required and must be an integer between 1 and 3650");
    }
    return new Loan(null, text(json, "bookId"), text(json, "memberId"), days.decimalValue().longValueExact(), null);
  }

  private static String text(ObjectNode json, String name) {
    JsonNode value = json.get(name);
    if (value == null || !value.isTextual() || value.asText().isEmpty() || !HttpUtil.isAtMost(value, 64)) {
      throw ApiException.badRequest("'" + name + "' is required and must be a string of 1 to 64 characters");
    }
    return value.asText();
  }

  static ObjectNode toJson(Loan loan) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", loan.id());
    json.put("bookId", loan.bookId());
    json.put("memberId", loan.memberId());
    json.put("days", loan.days());
    json.put("status", loan.status().text());
    return json;
  }
}
