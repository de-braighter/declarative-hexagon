package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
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
 */
public record Database(String address, String user, String password) {
  private static final String ADDRESS = "DATABASE_URL";
  private static final String USER = "DATABASE_USER";
  private static final String PASSWORD = "DATABASE_PASSWORD";
  private static final String MEMORY = "jdbc:h2:mem:";
  private static final String FILE = "jdbc:h2:file:";
  private static final String POSTGRESQL = "jdbc:postgresql:";
  /** H2 writes with a delay otherwise, and what it has answered would be gone when the process is killed. */
  private static final String WRITE_AT_ONCE = ";WRITE_DELAY=0";
  private static final String KEEP_OPEN = ";DB_CLOSE_DELAY=-1";

  public Database {
    // No message repeats the address, because a password may be part of it.
    if (List.of(MEMORY, FILE, POSTGRESQL).stream().noneMatch(address::startsWith)) {
      throw new IllegalArgumentException(ADDRESS + " must start with " + FILE + " or " + POSTGRESQL + ", or be the word memory");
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

  Aspect aspect() {
    if (address.startsWith(POSTGRESQL)) {
      HikariConfig pool = new HikariConfig();
      pool.setJdbcUrl(address);
      pool.setUsername(user);
      pool.setPassword(password);
      pool.setMinimumIdle(1);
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
