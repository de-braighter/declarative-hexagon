package cloud.debraighter.conventional.library;

import java.util.List;
import java.util.UUID;

class BookService {
  private final BookRepository repository;

  BookService(BookRepository repository) {
    this.repository = repository;
  }

  List<Book> list(String text, long limit, long offset) {
    return repository.findAll(text, limit, offset);
  }

  long count(String text) {
    return repository.count(text);
  }

  Book create(Book book) {
    Book created = book.withId(UUID.randomUUID().toString());
    repository.insert(created);
    return created;
  }

  Book get(String id) {
    return repository.findById(id).orElseThrow(() -> ApiException.notFound(id));
  }

  Book update(String id, Book book) {
    Book updated = book.withId(id);
    if (!repository.update(updated)) throw ApiException.notFound(id);
    return updated;
  }

  void delete(String id) {
    if (!repository.delete(id)) throw ApiException.notFound(id);
  }
}
