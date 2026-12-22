package cloud.debraighter.conventional.library;

record Member(String id, String name, String email) {
  Member withId(String id) {
    return new Member(id, name, email);
  }
}
