package cloud.debraighter.conventional.desk;

record Pickup(String id, String bookId, String memberId, long days, PickupStatus status) {
  Pickup with(String id, PickupStatus status) {
    return new Pickup(id, bookId, memberId, days, status);
  }
}
