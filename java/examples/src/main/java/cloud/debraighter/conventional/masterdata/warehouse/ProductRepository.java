package cloud.debraighter.conventional.masterdata.warehouse;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

class ProductRepository {
  private final DataSource dataSource;

  ProductRepository(DataSource dataSource) {
    this.dataSource = dataSource;
    try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
      statement.execute("create table if not exists products (id varchar primary key, name varchar, sku varchar)");
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  void insert(Product product) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "insert into products (id, name, sku) values (?, ?, ?)")) {
      statement.setString(1, product.id());
      statement.setString(2, product.name());
      statement.setString(3, product.sku());
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean update(Product product) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "update products set name = ?, sku = ? where id = ?")) {
      statement.setString(1, product.name());
      statement.setString(2, product.sku());
      statement.setString(3, product.id());
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  boolean delete(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("delete from products where id = ?")) {
      statement.setString(1, id);
      return statement.executeUpdate() > 0;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  Optional<Product> findById(String id) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from products where id = ?")) {
      statement.setString(1, id);
      try (ResultSet rows = statement.executeQuery()) {
        return rows.next() ? Optional.of(map(rows)) : Optional.empty();
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  List<Product> findAll() {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement("select * from products order by id");
        ResultSet rows = statement.executeQuery()) {
      List<Product> products = new ArrayList<>();
      while (rows.next()) products.add(map(rows));
      return products;
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Product map(ResultSet rows) throws SQLException {
    return new Product(rows.getString("id"), rows.getString("name"), rows.getString("sku"));
  }
}
