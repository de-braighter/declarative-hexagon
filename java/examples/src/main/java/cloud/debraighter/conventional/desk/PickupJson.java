package cloud.debraighter.conventional.desk;

import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;

/** Pickups as JSON, for the controller and for the events. */
final class PickupJson {
  private static final Set<String> LOAN_FIELDS = Set.of("id", "bookId", "memberId", "days", "status");
  private static final List<String> LOAN_STATES = List.of("requested", "active", "rejected", "returned");

  private PickupJson() {}

  /** Reads the loan that the library announces. It has to keep the contract of that message. */
  static Pickup fromLoan(ObjectNode loan) {
    loan.fieldNames().forEachRemaining(field -> {
      if (!LOAN_FIELDS.contains(field)) throw new IllegalArgumentException("Unknown field '" + field + "'");
    });
    JsonNode status = loan.get("status");
    if (status == null || !status.isTextual() || !LOAN_STATES.contains(status.asText())) {
      throw new IllegalArgumentException("'status' is required and must be a state of a loan");
    }
    JsonNode days = loan.get("days");
    if (!HttpUtil.isIntegerBetween(days, 1, 3650)) {
      throw new IllegalArgumentException("'days' is required and must be an integer between 1 and 3650");
    }
    return new Pickup(
        text(loan, "id"), text(loan, "bookId"), text(loan, "memberId"),
        days.decimalValue().longValueExact(), PickupStatus.WAITING);
  }

  private static String text(ObjectNode json, String name) {
    JsonNode value = json.get(name);
    if (value == null || !value.isTextual() || (!name.equals("id") && value.asText().isEmpty())) {
      throw new IllegalArgumentException("'" + name + "' is required and must be a string");
    }
    return value.asText();
  }

  static ObjectNode toJson(Pickup pickup) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", pickup.id());
    json.put("bookId", pickup.bookId());
    json.put("memberId", pickup.memberId());
    json.put("days", pickup.days());
    json.put("status", pickup.status().text());
    return json;
  }
}
