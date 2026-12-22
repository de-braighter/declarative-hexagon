package cloud.debraighter.conventional.masterdata.warehouse;

record Product(String id, String name, String sku) {
  Product withId(String id) {
    return new Product(id, name, sku);
  }
}
