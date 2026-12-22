package cloud.debraighter.conventional.library;

record Book(String id, String title, String author, Long year) {
  Book withId(String id) {
    return new Book(id, title, author, year);
  }
}
