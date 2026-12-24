package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.h2.jdbcx.JdbcDataSource;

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
  /** PostgreSQL cuts a longer name without a word, in bytes. */
  private static final int LONGEST_NAME = 63;
  private static final String KEEP_OPEN = ";DB_CLOSE_DELAY=-1";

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

  /** The schema of the part, which is there afterwards. */
  private String schema() {
    try (Connection connection = DriverManager.getConnection(address, user, password)) {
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
    } catch (SQLException e) {
      throw new IllegalStateException("The schema of the part " + part + " could not be made: " + e.getMessage(), e);
    }
  }

  private static boolean exists(Connection connection, String schema) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement("select 1 from pg_namespace where nspname = ?")) {
      query.setString(1, schema);
      return query.executeQuery().next();
    }
  }

  Aspect aspect() {
    if (address.startsWith(POSTGRESQL)) {
      HikariConfig pool = new HikariConfig();
      pool.setJdbcUrl(address);
      pool.setUsername(user);
      pool.setPassword(password);
      pool.setMinimumIdle(1);
      if (part != null) pool.setSchema(schema());
      return SqlStoreDelegate.lasting(new HikariDataSource(pool));
    }
    JdbcDataSource file = new JdbcDataSource();
    file.setURL(address + (lasts() ? WRITE_AT_ONCE : "") + KEEP_OPEN);
    if (user != null) file.setUser(user);
    if (password != null) file.setPassword(password);
    return lasts() ? SqlStoreDelegate.lasting(file) : SqlStoreDelegate.aspect(file);
  }

  /** Keeps the address and the password out of every log. */
  @Override
  public String toString() {
    return !lasts() ? "memory" : address.startsWith(FILE) ? "a file" : "PostgreSQL";
  }
}
