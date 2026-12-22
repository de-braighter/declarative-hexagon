package cloud.debraighter.conventional.masterdata.catalog;

import cloud.debraighter.hexagon.messages.Broker;

/** Tells the other systems about every change of a product. */
class ProductEvents {
  private final Broker broker;

  ProductEvents(Broker broker) {
    this.broker = broker;
  }

  void created(Product product) {
    broker.publish("product.created", ProductJson.toJson(product));
  }

  void updated(Product product) {
    broker.publish("product.updated", ProductJson.toJson(product));
  }

  void deleted(Product product) {
    broker.publish("product.deleted", ProductJson.toJson(product));
  }
}
