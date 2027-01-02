package cloud.debraighter.hexagon.sql;

import java.sql.SQLException;
import java.util.Set;
import javax.sql.DataSource;

/** What two databases say in different words. Everything else in this module is the same SQL for both. */
enum Dialect {
  H2("decfloat", "varchar", "", "", "random_uuid()", "blob"),
  /**
   * How PostgreSQL sorts and what it takes for a small letter depends on how it was installed. So both are
   * named: texts sort by their code, as in H2, and a search knows the letters of every language.
   */
  POSTGRESQL("numeric", "varchar collate \"C\"", " collate \"C\"", " collate \"und-x-icu\"", "gen_random_uuid()", "bytea");

  /** The types of the contract that a column can hold. */
  static final Set<String> TYPES = Set.of("string", "integer", "number", "boolean", "array", "object");
  /** PostgreSQL cuts off what is longer, without a word. */
  private static final int LONGEST_NAME = 63;

  private final String number;
  private final String text;
  private final String byCode;
  private final String everyLanguage;
  private final String unique;
  private final String bytes;

  Dialect(String number, String text, String byCode, String everyLanguage, String unique, String bytes) {
    this.number = number;
    this.text = text;
    this.byCode = byCode;
    this.everyLanguage = everyLanguage;
    this.unique = unique;
    this.bytes = bytes;
  }

  static Dialect of(DataSource dataSource) {
    try (var connection = dataSource.getConnection()) {
      return of(connection.getMetaData().getDatabaseProductName());
    } catch (SQLException e) {
      throw new IllegalStateException("The database does not answer: " + e.getMessage(), e);
    }
  }

  static Dialect of(String product) {
    return switch (product) {
      case "H2" -> H2;
      case "PostgreSQL" -> POSTGRESQL;
      default -> throw new IllegalArgumentException("This store speaks to H2 and PostgreSQL, not to " + product);
    };
  }

  /** @param type a type of the contract */
  String column(String type) {
    return switch (type) {
      case "string", "array", "object" -> text; // a list or an object is kept as JSON
      case "integer" -> "bigint";
      case "number" -> number;
      case "boolean" -> "boolean";
      default -> throw new IllegalArgumentException("A column cannot hold the type '" + type + "'");
    };
  }

  /** A column in the order of its values, a text by the codes of its letters. */
  String ordered(String column, String type) {
    return column + (type.equals("string") ? byCode : "");
  }

  /** Items without a value come first upwards and last downwards. */
  String sorted(String column, String type, boolean descending) {
    return ordered(column, type) + (descending ? " desc nulls last" : " nulls first");
  }

  String lower(String text) {
    return "lower(" + text + everyLanguage + ")";
  }

  /** A new text for each row. */
  String unique() {
    return "cast(" + unique + " as varchar)";
  }

  /** The type of a column that holds bytes. */
  String bytes() {
    return bytes;
  }

  boolean fits(String name) {
    return this == H2 || name.length() <= LONGEST_NAME;
  }
}
