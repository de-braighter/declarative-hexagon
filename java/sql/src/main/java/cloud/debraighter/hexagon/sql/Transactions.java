package cloud.debraighter.hexagon.sql;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * The connections of an application, on which several statements can belong together. Whoever asks for a connection
 * inside of {@link #transact} gets the one of the transaction, so the stores need not know of it. A transaction
 * belongs to its thread.
 */
public final class Transactions implements DataSource {
  private record UnderWay(Connection connection, List<Runnable> afterCommit) {}

  private final DataSource connections;
  private final ThreadLocal<UnderWay> underWay = new ThreadLocal<>();

  public Transactions(DataSource connections) {
    this.connections = connections;
  }

  public boolean isUnderWay() {
    return underWay.get() != null;
  }

  /** Runs the work in one transaction, or in the one under way. It is stored when the work returns. */
  public <T> T transact(Supplier<T> work) {
    if (isUnderWay()) return work.get();
    List<Runnable> afterCommit = new ArrayList<>();
    T answer;
    try (Connection connection = connections.getConnection()) {
      answer = begun(connection, afterCommit, work);
    } catch (SQLException e) {
      throw new IllegalStateException("The change could not be stored: " + e.getMessage(), e);
    }
    afterCommit.forEach(Runnable::run);
    return answer;
  }

  private <T> T begun(Connection connection, List<Runnable> afterCommit, Supplier<T> work) throws SQLException {
    connection.setAutoCommit(false);
    underWay.set(new UnderWay(lent(connection), afterCommit));
    boolean stored = false;
    try {
      T answer = work.get();
      connection.commit();
      stored = true;
      return answer;
    } finally {
      underWay.remove();
      if (!stored) rollBack(connection);
      connection.setAutoCommit(true);
    }
  }

  /** What asked for the rollback is what the caller has to hear. A connection that cannot roll back is of no use any more. */
  private static void rollBack(Connection connection) {
    try {
      connection.rollback();
    } catch (SQLException e) {
      Logger.getLogger(Transactions.class.getName()).fine(() -> "The rollback failed: " + e.getMessage());
    }
  }

  /** Does the work once the transaction under way is stored, and never if it is not. */
  public void afterCommit(Runnable work) {
    if (isUnderWay()) underWay.get().afterCommit().add(work);
    else work.run();
  }

  /** Runs the work as if no transaction were under way. */
  public <T> T outside(Supplier<T> work) {
    UnderWay now = underWay.get();
    underWay.remove();
    try {
      return work.get();
    } finally {
      if (now != null) underWay.set(now);
    }
  }

  @Override
  public Connection getConnection() throws SQLException {
    return isUnderWay() ? underWay.get().connection() : connections.getConnection();
  }

  /** The connection as a statement gets it: whoever closes it only gives it back to the transaction. */
  private static Connection lent(Connection connection) {
    return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] {Connection.class},
        (proxy, method, arguments) -> {
          if (method.getName().equals("close")) return null;
          try {
            return method.invoke(connection, arguments);
          } catch (InvocationTargetException e) {
            throw e.getCause();
          }
        });
  }

  @Override
  public Connection getConnection(String user, String password) throws SQLException {
    return connections.getConnection(user, password);
  }

  @Override
  public PrintWriter getLogWriter() throws SQLException {
    return connections.getLogWriter();
  }

  @Override
  public void setLogWriter(PrintWriter writer) throws SQLException {
    connections.setLogWriter(writer);
  }

  @Override
  public void setLoginTimeout(int seconds) throws SQLException {
    connections.setLoginTimeout(seconds);
  }

  @Override
  public int getLoginTimeout() throws SQLException {
    return connections.getLoginTimeout();
  }

  @Override
  public Logger getParentLogger() {
    return Logger.getLogger(Transactions.class.getPackageName());
  }

  @Override
  public <T> T unwrap(Class<T> type) throws SQLException {
    return connections.unwrap(type);
  }

  @Override
  public boolean isWrapperFor(Class<?> type) throws SQLException {
    return connections.isWrapperFor(type);
  }
}
