package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.messages.Postbox;
import cloud.debraighter.hexagon.sql.OwnTables;
import cloud.debraighter.hexagon.sql.SqlPostbox;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import cloud.debraighter.hexagon.sql.Transactions;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.postgresql.ds.PGSimpleDataSource;

/**
 * Where an application keeps its data. It belongs to the place where the application runs, so it comes
 * from the environment and never from the files of the application.
 *
 * @param address a JDBC address of H2 or PostgreSQL
 * @param user who the application is for the database, or null
 * @param password or null
 * @param part the part of the application that keeps its data here, or null for the application itself
 */
public record Database(String address, String user, String password, String part) {
  private static final String ADDRESS = "DATABASE_URL";
  private static final String USER = "DATABASE_USER";
  private static final String PASSWORD = "DATABASE_PASSWORD";
  private static final String MEMORY = "jdbc:h2:mem:";
  private static final String FILE = "jdbc:h2:file:";
  private static final String POSTGRESQL = "jdbc:postgresql:";
  /** H2 writes with a delay otherwise, and what it has answered would be gone when the process is killed. */
  private static final String WRITE_AT_ONCE = ";WRITE_DELAY=0";
  private static final String KEEP_OPEN = ";DB_CLOSE_DELAY=-1";
  /** PostgreSQL cuts a longer name without a word, in bytes. */
  private static final int LONGEST_NAME = 63;
  /** How long a connection of the pool may take to show that it still reaches the server. */
  private static final int SECONDS_TO_ANSWER = 5;
  /** Has to be said, because H2 remembers the other word in the file. */
  private static final String CLOSE_WITH_CONNECTION = ";DB_CLOSE_DELAY=0";

  public Database(String address, String user, String password) {
    this(address, user, password, null);
  }

  public Database {
    // No message repeats the address, because a password may be part of it.
    if (List.of(MEMORY, FILE, POSTGRESQL).stream().noneMatch(address::startsWith)) {
      throw new IllegalArgumentException(ADDRESS + " must start with " + FILE + " or " + POSTGRESQL + ", or be the word memory");
    }
    if (address.startsWith(POSTGRESQL) && address.split("\\?", 2)[0].contains("@")) {
      throw new IllegalArgumentException(ADDRESS + " must not hold a user before the host. Name them in " + USER + " and " + PASSWORD);
    }
    if (address.startsWith(FILE) && address.contains(";")) {
      throw new IllegalArgumentException(ADDRESS + " must be the path of a file only, without settings after a semicolon");
    }
  }

  /** A database in memory with this name. An address may stand in its place. */
  public static Database named(String name) {
    return new Database(name.startsWith("jdbc:") ? name : MEMORY + name, null, null);
  }

  /**
   * The database that the environment names, or one in memory.
   *
   * @param signIn whether real persons use the application. Nobody should lose their data by an oversight
   */
  public static Database of(Map<String, String> environment, boolean signIn) {
    String address = environment.getOrDefault(ADDRESS, "");
    if (address.isBlank()) {
      if (environment.containsKey(USER) || environment.containsKey(PASSWORD)) {
        throw new IllegalArgumentException("There are settings for a database, but " + ADDRESS + " is missing");
      }
      if (signIn) {
        throw new IllegalArgumentException("Persons sign in, but nothing says where their data goes. Name a database in "
            + ADDRESS + ", or write " + ADDRESS + "=memory if it may be lost");
      }
    }
    if (address.isBlank() || address.equals("memory")) return named("application");
    return new Database(address, environment.get(USER), environment.get(PASSWORD));
  }

  boolean lasts() {
    return !address.startsWith(MEMORY);
  }

  /**
   * The database of a part. It does not know that it is a part, so nothing of it may stand among the tables
   * of the others: it gets a file beside the one of the application, or a schema beside its schema.
   *
   * @param name such as library, or lending.library for a part of a part
   */
  Database part(String name) {
    return address.startsWith(POSTGRESQL) ? new Database(address, user, password, name)
        : new Database(address + "-" + name, user, password);
  }

  /** Opens a connection at each call, in the schema of the part. */
  private DataSource postgresql() {
    PGSimpleDataSource server = new PGSimpleDataSource() {
      @Override
      public Connection getConnection() throws SQLException {
        Connection connection = super.getConnection();
        try {
          if (part != null) connection.setSchema(schema(connection));
          return connection;
        } catch (SQLException | RuntimeException e) {
          connection.close();
          throw e;
        }
      }
    };
    // The driver writes an address that it does not understand into the log, whole, before it refuses it.
    Logger driver = Logger.getLogger("org.postgresql");
    Level before = driver.getLevel();
    driver.setLevel(Level.OFF);
    try {
      server.setUrl(address);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(ADDRESS + " is no address that the driver of PostgreSQL understands. It looks like "
          + POSTGRESQL + "//host/name"); // the cause repeats it
    } finally {
      driver.setLevel(before);
    }
    if (user != null) server.setUser(user);
    if (password != null) server.setPassword(password);
    return server;
  }

  /** The schema of the part, which is there afterwards. */
  private String schema(Connection connection) throws SQLException {
    if (connection.getSchema() == null) {
      throw new IllegalArgumentException("The schema that " + ADDRESS + " names is not there. Make it first");
    }
    String schema = connection.getSchema() + "-" + part;
    if (schema.getBytes(StandardCharsets.UTF_8).length > LONGEST_NAME) {
      throw new IllegalArgumentException("PostgreSQL has no room for the name of the schema " + schema);
    }
    // Whoever may not make a schema can still use one that is there.
    if (exists(connection, schema)) return schema;
    try (Statement statement = connection.createStatement()) {
      statement.execute("create schema \"" + schema.replace("\"", "\"\"") + "\"");
    } catch (SQLException e) {
      // Another instance of the application may have been faster.
      if (!exists(connection, schema)) throw e;
    }
    return schema;
  }

  private static boolean exists(Connection connection, String schema) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement("select 1 from pg_namespace where nspname = ?")) {
      query.setString(1, schema);
      return query.executeQuery().next();
    }
  }

  /** Throws if the driver does not understand the address, so that this shows before anything has started. */
  void understood() {
    if (address.startsWith(POSTGRESQL)) postgresql();
  }

  /** @param says hears what is worth knowing about the data */
  Aspect aspect(Consumer<String> says) {
    return aspect(says, tables -> {});
  }

  /** Where the messages of a part go that its database keeps, and what ends that before the database closes. */
  @FunctionalInterface
  interface Keeper {
    Runnable keep(Postbox postbox);
  }

  Aspect aspect(Consumer<String> says, Consumer<OwnTables> opened) {
    return aspect(says, opened, postbox -> () -> {});
  }

  /**
   * @param opened hears of the tables on a database server, which somebody may change while the application runs
   * @param keeper gets the postbox where the data outlives the process
   */
  Aspect aspect(Consumer<String> says, Consumer<OwnTables> opened, Keeper keeper) {
    if (address.startsWith(POSTGRESQL)) {
      DataSource server = postgresql();
      // The first call opens the pool, so an application that keeps nothing itself needs no connection.
      AtomicReference<OwnTables> known = new AtomicReference<>();
      HikariDataSource pool = new HikariDataSource() {
        @Override
        public Connection getConnection() throws SQLException {
          known.get().stillKnown(); // the pool would try again and again
          // Hikari asks a connection only when it has rested for half a second, so after a restart of the server, or
          // once somebody ended the connections, the first statement would fail. Each of the pool may have ended.
          for (int attempt = 0; attempt < getMaximumPoolSize(); attempt++) {
            Connection connection = super.getConnection();
            if (connection.isValid(SECONDS_TO_ANSWER)) return connection;
            evictConnection(connection);
          }
          return super.getConnection();
        }
      };
      Transactions connections = new Transactions(pool);
      Runnable end = keeper.keep(new SqlPostbox(connections));
      OwnTables tables = new OwnTables(server, says) {
        @Override
        public void close() {
          end.run();
          pool.close();
          super.close();
        }
      };
      known.set(tables);
      opened.accept(tables);
      pool.setMinimumIdle(1);
      pool.setDataSource(new PGSimpleDataSource() {
        @Override
        public Connection getConnection() throws SQLException {
          return tables.join(server.getConnection());
        }
      });
      return SqlStoreDelegate.aspect(connections, tables);
    }
    if (!lasts()) {
      DataSource memory = h2(address + KEEP_OPEN);
      return SqlStoreDelegate.aspect(memory, new OwnTables(memory, says));
    }
    Path name = file(address.substring(FILE.length()));
    Transactions connections = new Transactions(h2(FILE + name + WRITE_AT_ONCE + KEEP_OPEN));
    Runnable end = keeper.keep(new SqlPostbox(connections));
    return SqlStoreDelegate.aspect(connections,
        new FileStorage(name, path -> h2(FILE + path + WRITE_AT_ONCE + CLOSE_WITH_CONNECTION), says, end));
  }

  private DataSource h2(String address) {
    JdbcDataSource database = new JdbcDataSource();
    database.setURL(address);
    if (user != null) database.setUser(user);
    if (password != null) database.setPassword(password);
    return database;
  }

  /** As H2 reads it: a path may start at the home of the user. */
  private static Path file(String path) {
    Path name = path.startsWith("~/") ? Path.of(System.getProperty("user.home"), path.substring(2)) : Path.of(path);
    return name.toAbsolutePath().normalize();
  }

  /** Keeps the address and the password out of every log. */
  @Override
  public String toString() {
    return !lasts() ? "memory" : address.startsWith(FILE) ? "a file" : "PostgreSQL";
  }
}
