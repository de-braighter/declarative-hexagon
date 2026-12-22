package cloud.debraighter.conventional.masterdata.warehouse;

import cloud.debraighter.hexagon.messages.Broker;

/** Hears of every change of a product and keeps the copy in step. */
class ProductEvents {
  ProductEvents(Broker broker, ProductRepository repository) {
    broker.subscribe("product.created", message -> repository.insert(ProductJson.fromMessage(message)));
    broker.subscribe("product.updated", message -> {
      Product product = ProductJson.fromMessage(message);
      if (!repository.update(product)) throw new IllegalStateException("No product with id " + product.id());
    });
    broker.subscribe("product.deleted", message -> {
      Product product = ProductJson.fromMessage(message);
      if (!repository.delete(product.id())) throw new IllegalStateException("No product with id " + product.id());
    });
  }
}
