package cloud.debraighter.conventional.masterdata.catalog;

import cloud.debraighter.conventional.library.ApiException;
import java.util.List;
import java.util.UUID;

class ProductService {
  private final ProductRepository repository;
  private final ProductEvents events;

  ProductService(ProductRepository repository, ProductEvents events) {
    this.repository = repository;
    this.events = events;
  }

  List<Product> list() {
    return repository.findAll();
  }

  Product create(Product product) {
    Product created = product.withId(UUID.randomUUID().toString());
    repository.insert(created);
    events.created(created);
    return created;
  }

  Product get(String id) {
    return repository.findById(id).orElseThrow(() -> ApiException.notFound(id));
  }

  Product update(String id, Product product) {
    Product updated = product.withId(id);
    if (!repository.update(updated)) throw ApiException.notFound(id);
    events.updated(updated);
    return updated;
  }

  void delete(String id) {
    Product deleted = get(id);
    if (!repository.delete(id)) throw ApiException.notFound(id);
    events.deleted(deleted);
  }
}
