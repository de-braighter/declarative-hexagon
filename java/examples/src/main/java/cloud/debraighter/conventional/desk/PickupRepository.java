package cloud.debraighter.conventional.desk;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

class PickupRepository {
  private final DataSource dataSource;

  PickupRepository(DataSource dataSource) {
    this.dataSource = dataSource;
    try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
      statement.execute("create table if not exists pickups ("
          + "id varchar primary key, book_id varchar, member_id varchar, days bigint, status varchar)");
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insert(Pickup pickup) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "insert into pickups (id, book_id, member_id, days, status) values (?, ?, ?, ?, ?)")) {
      statement.setString(1, pickup.id());
      statement.setString(2, pickup.bookId());
      statement.setString(3, pickup.memberId());
      statement.setLong(4, pickup.days());
      statement.setString(5, pickup.status().text());
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void updateStatus(String id, PickupStatus status) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("update pickups set status = ? where id = ?")) {
      statement.setString(1, status.text());
      statement.setString(2, id);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  Optional<Pickup> findById(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from pickups where id = ?")) {
      statement.setString(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? Optional.of(map(rows)) : Optional.empty();
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  List<Pickup> findAll(PickupStatus status) {
    String sql = "select * from pickups" + (status == null ? "" : " where status = ?") + " order by id";
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      if (status != null) statement.setString(1, status.text());
      try (ResultSet rows = statement.executeQuery()) {
        List<Pickup> pickups = new ArrayList<>();
        while (rows.next()) pickups.add(map(rows));
        return pickups;
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Pickup map(ResultSet rows) throws SQLException {
    return new Pickup(
        rows.getString("id"), rows.getString("book_id"), rows.getString("member_id"), rows.getLong("days"),
        PickupStatus.of(rows.getString("status")).orElseThrow());
  }
}
