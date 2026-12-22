package cloud.debraighter.conventional.library;

import cloud.debraighter.hexagon.messages.Broker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The events of a loan: what goes out and what comes in. */
class LoanEvents {
  private final Broker broker;

  LoanEvents(Broker broker) {
    this.broker = broker;
  }

  void approved(Loan loan) {
    broker.publish("loan.approved", LoanJson.toJson(loan));
  }

  void returned(Loan loan) {
    broker.publish("loan.returned", LoanJson.toJson(loan));
  }

  void listen(LoanService service) {
    broker.subscribe("desk.book-returned", message -> service.giveBack(loanId(message)));
  }

  private static String loanId(ObjectNode message) {
    JsonNode id = message.get("id");
    if (id == null || !id.isTextual() || id.asText().isEmpty() || message.size() != 1) {
      throw new IllegalArgumentException("A message on desk.book-returned carries the id of the loan and nothing else");
    }
    return id.asText();
  }
}
