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

class LoanRepository {
  private final DataSource dataSource;

  LoanRepository(DataSource dataSource) {
    this.dataSource = dataSource;
    try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
      statement.execute("create table if not exists loans ("
          + "id varchar primary key, book_id varchar, member_id varchar, days bigint, status varchar)");
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insert(Loan loan) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "insert into loans (id, book_id, member_id, days, status) values (?, ?, ?, ?, ?)")) {
      statement.setString(1, loan.id());
      statement.setString(2, loan.bookId());
      statement.setString(3, loan.memberId());
      statement.setLong(4, loan.days());
      statement.setString(5, loan.status().text());
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void updateStatus(String id, LoanStatus status) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("update loans set status = ? where id = ?")) {
      statement.setString(1, status.text());
      statement.setString(2, id);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  Optional<Loan> findById(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from loans where id = ?")) {
      statement.setString(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? Optional.of(map(rows)) : Optional.empty();
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  List<Loan> findAll(LoanStatus status) {
    String sql = "select * from loans" + (status == null ? "" : " where status = ?") + " order by id";
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      if (status != null) statement.setString(1, status.text());
      try (ResultSet rows = statement.executeQuery()) {
        List<Loan> loans = new ArrayList<>();
        while (rows.next()) loans.add(map(rows));
        return loans;
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Loan map(ResultSet rows) throws SQLException {
    return new Loan(
        rows.getString("id"), rows.getString("book_id"), rows.getString("member_id"), rows.getLong("days"),
        LoanStatus.of(rows.getString("status")).orElseThrow());
  }
}
