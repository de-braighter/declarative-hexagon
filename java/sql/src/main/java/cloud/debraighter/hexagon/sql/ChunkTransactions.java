package cloud.debraighter.hexagon.sql;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

final class ChunkTransactions {
  private ChunkTransactions() {}

  @FunctionalInterface
  interface Work<T> {
    T apply(Connection connection) throws SQLException;
  }

  static <T> T commit(DataSource source, Work<T> work) throws SQLException {
    try (var connection = source.getConnection()) {
      connection.setAutoCommit(false);
      try {
        T result = work.apply(connection);
        connection.commit();
        return result;
      } catch (SQLException | RuntimeException failure) {
        try {
          connection.rollback();
        } catch (SQLException rollbackFailure) {
          failure.addSuppressed(rollbackFailure);
        }
        throw failure;
      }
    }
  }
}
