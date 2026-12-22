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

class MemberRepository {
  private final DataSource dataSource;

  MemberRepository(DataSource dataSource) {
    this.dataSource = dataSource;
    try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
      statement.execute("create table if not exists members (id varchar primary key, name varchar, email varchar)");
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insert(Member member) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "insert into members (id, name, email) values (?, ?, ?)")) {
      statement.setString(1, member.id());
      statement.setString(2, member.name());
      statement.setString(3, member.email());
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean update(Member member) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "update members set name = ?, email = ? where id = ?")) {
      statement.setString(1, member.name());
      statement.setString(2, member.email());
      statement.setString(3, member.id());
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean delete(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("delete from members where id = ?")) {
      statement.setString(1, id);
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  Optional<Member> findById(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from members where id = ?")) {
      statement.setString(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? Optional.of(map(rows)) : Optional.empty();
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  List<Member> findAll() {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from members order by id");
        ResultSet rows = statement.executeQuery()) {
      List<Member> members = new ArrayList<>();
      while (rows.next()) members.add(map(rows));
      return members;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Member map(ResultSet rows) throws SQLException {
    return new Member(rows.getString("id"), rows.getString("name"), rows.getString("email"));
  }
}
