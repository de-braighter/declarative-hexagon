package cloud.debraighter.conventional.desk;

import cloud.debraighter.conventional.library.HttpUtil;
import cloud.debraighter.hexagon.messages.Broker;

/** The events of the desk: what comes in from the library and what goes back to it. */
class PickupEvents {
  private final Broker broker;

  PickupEvents(Broker broker) {
    this.broker = broker;
  }

  void returned(Pickup pickup) {
    broker.publish("desk.book-returned", HttpUtil.JSON.createObjectNode().put("id", pickup.id()));
  }

  void listen(PickupService service) {
    broker.subscribe("loan.approved", message -> service.expect(PickupJson.fromLoan(message)));
  }
}
