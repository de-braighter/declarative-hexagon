package cloud.debraighter.conventional.library;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

class BookRepository {
  private static final String SEARCH =
      " where position(lower(?) in lower(title)) > 0 or position(lower(?) in lower(author)) > 0";

  private final DataSource dataSource;

  BookRepository(DataSource dataSource) {
    this.dataSource = dataSource;
    try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
      statement.execute("create table if not exists books ("
          + "id varchar primary key, title varchar, author varchar, publication_year bigint)");
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insert(Book book) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "insert into books (id, title, author, publication_year) values (?, ?, ?, ?)")) {
      statement.setString(1, book.id());
      statement.setString(2, book.title());
      statement.setString(3, book.author());
      statement.setObject(4, book.year());
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean update(Book book) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "update books set title = ?, author = ?, publication_year = ? where id = ?")) {
      statement.setString(1, book.title());
      statement.setString(2, book.author());
      statement.setObject(3, book.year());
      statement.setString(4, book.id());
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean delete(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("delete from books where id = ?")) {
      statement.setString(1, id);
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  Optional<Book> findById(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from books where id = ?")) {
      statement.setString(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? Optional.of(map(rows)) : Optional.empty();
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  List<Book> findAll(String text, long limit, long offset) {
    String sql = "select * from books" + (text == null ? "" : SEARCH) + " order by id offset ? rows fetch next ? rows only";
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      int index = 1;
      if (text != null) {
        statement.setString(index++, text);
        statement.setString(index++, text);
      }
      statement.setLong(index++, offset);
      statement.setLong(index, limit);
      try (ResultSet rows = statement.executeQuery()) {
        List<Book> books = new ArrayList<>();
        while (rows.next()) books.add(map(rows));
        return books;
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  long count(String text) {
    String sql = "select count(*) from books" + (text == null ? "" : SEARCH);
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      if (text != null) {
        statement.setString(1, text);
        statement.setString(2, text);
      }
      try (ResultSet rows = statement.executeQuery()) {
        rows.next();
        return rows.getLong(1);
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Book map(ResultSet rows) throws SQLException {
    return new Book(
        rows.getString("id"), rows.getString("title"), rows.getString("author"),
        (Long) rows.getObject("publication_year"));
  }
}
