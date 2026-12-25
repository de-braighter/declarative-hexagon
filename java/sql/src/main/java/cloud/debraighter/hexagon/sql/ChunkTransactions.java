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

  /** The types of an exact decimal and of a long text, which H2 and PostgreSQL name apart. */
  record Types(String decimal, String text) {}

  /** The types in the database of the connection: PostgreSQL's, or H2's. */
  static Types typesOf(Connection connection) throws SQLException {
    return connection.getMetaData().getDatabaseProductName().equals("PostgreSQL") ? new Types("numeric", "text")
        : new Types("decfloat", "clob");
  }

  /** The most digits of a price before and after its point: as many as a rule computes with, and fewer than either database holds. */
  static final int MOST_PRICE_DIGITS = 1_000;

  /**
   * The text, if both databases keep it as it is: PostgreSQL holds no NUL and pgjdbc writes a lone surrogate as a
   * question mark, while H2 would keep both. Both builds refuse such a text, so they store alike.
   */
  static String plain(String text) {
    if (text.indexOf('\0') >= 0 || !isWellFormed(text)) throw new IllegalArgumentException("malformed text");
    return text;
  }

  private static boolean isWellFormed(String text) {
    for (int position = 0; position < text.length(); position++) {
      char unit = text.charAt(position);
      if (Character.isHighSurrogate(unit) && position + 1 < text.length() && Character.isLowSurrogate(text.charAt(position + 1))) position++;
      else if (Character.isSurrogate(unit)) return false;
    }
    return true;
  }

  /** The price, if both databases hold it exactly. */
  static java.math.BigDecimal price(java.math.BigDecimal price) {
    if (price.scale() > MOST_PRICE_DIGITS || price.precision() - price.scale() > MOST_PRICE_DIGITS) {
      throw new IllegalArgumentException("invalid price");
    }
    return price;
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
