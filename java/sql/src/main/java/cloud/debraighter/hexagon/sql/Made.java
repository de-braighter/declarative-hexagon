package cloud.debraighter.hexagon.sql;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** What the application has made in its database, as the database itself has recorded it. */
final class Made {
  /** @param served whether the contract knew the column when the application last started */
  record Column(String type, boolean served) {}

  /**
   * What an entry that has run says, so that an older version can judge it without having it in its file.
   *
   * @param visited whether an older version has started since, which wrote without knowing the entry
   */
  record Words(String fingerprint, String words, boolean visited) {}

  private static final String COLUMNS = Sql.name("__hexagon_columns");
  private static final String TABLES = Sql.name("__hexagon_tables");
  private static final String ENTRIES = Sql.name("__hexagon_migrations");
  /** A table of its own, so that a build from before it reads and writes the other three unchanged. */
  private static final String WORDS = Sql.name("__hexagon_words");
  private static final String SHAPES = Sql.name("__hexagon_shapes");

  final Map<String, Map<String, Column>> tables = new TreeMap<>();
  /** What the rows of a table were last checked against, by table. */
  final Map<String, String> checked = new HashMap<>();
  /** The entries of the migrations that have run: name and fingerprint. */
  final List<List<String>> entries = new ArrayList<>();
  /** The words of the entries by their position, where the record holds them. */
  final Map<Integer, Words> words = new TreeMap<>();
  /** What the contract of the last start said inside each column of a list or an object, see {@link Shapes}. */
  final Map<String, String> shapes = new TreeMap<>();

  static boolean exists(Sql sql) throws SQLException {
    return !sql.columns("__hexagon_migrations").isEmpty();
  }

  static void makeRecord(Sql sql) throws SQLException {
    sql.execute("create table if not exists " + COLUMNS + " (table_name varchar, column_name varchar, type varchar,"
        + " served boolean, primary key (table_name, column_name))");
    sql.execute("create table if not exists " + TABLES + " (table_name varchar primary key, checked varchar)");
    sql.execute("create table if not exists " + ENTRIES + " (position integer primary key, name varchar, fingerprint varchar)");
    sql.execute("create table if not exists " + WORDS + " (position integer primary key, fingerprint varchar, words varchar,"
        + " visited boolean)");
    sql.execute("create table if not exists " + SHAPES + " (place varchar primary key, shape varchar)");
    MessageTables.make(sql);
    Numbers.make(sql);
    FileContents.make(sql);
  }

  static Made read(Sql sql) throws SQLException {
    Made made = new Made();
    try (var statement = sql.connection().createStatement()) {
      try (var rows = statement.executeQuery("select table_name, column_name, type, served from " + COLUMNS)) {
        while (rows.next()) {
          made.tables.computeIfAbsent(rows.getString(1), table -> new TreeMap<>())
              .put(rows.getString(2), new Column(rows.getString(3), rows.getBoolean(4)));
        }
      }
      try (var rows = statement.executeQuery("select table_name, checked from " + TABLES)) {
        while (rows.next()) made.checked.put(rows.getString(1), rows.getString(2));
      }
      try (var rows = statement.executeQuery("select name, fingerprint from " + ENTRIES + " order by position")) {
        while (rows.next()) made.entries.add(List.of(rows.getString(1), rows.getString(2)));
      }
    }
    // A record from before the words has no table for them.
    if (sql.columns("__hexagon_words").isEmpty()) return made;
    try (var statement = sql.connection().createStatement();
        var rows = statement.executeQuery("select position, fingerprint, words, visited from " + WORDS)) {
      while (rows.next()) made.words.put(rows.getInt(1), new Words(rows.getString(2), rows.getString(3), rows.getBoolean(4)));
    }
    if (sql.columns("__hexagon_shapes").isEmpty()) return made;
    try (var statement = sql.connection().createStatement();
        var rows = statement.executeQuery("select place, shape from " + SHAPES)) {
      while (rows.next()) made.shapes.put(rows.getString(1), rows.getString(2));
    }
    return made;
  }

  void write(Sql sql) throws SQLException {
    for (String record : List.of(COLUMNS, TABLES, ENTRIES, WORDS, SHAPES)) sql.execute("delete from " + record);
    for (var table : tables.entrySet()) {
      for (var column : table.getValue().entrySet()) {
        sql.execute("insert into " + COLUMNS + " values (?, ?, ?, ?)",
            table.getKey(), column.getKey(), column.getValue().type(), column.getValue().served());
      }
      sql.execute("insert into " + TABLES + " values (?, ?)", table.getKey(), checked.get(table.getKey()));
    }
    for (int i = 0; i < entries.size(); i++) {
      sql.execute("insert into " + ENTRIES + " values (?, ?, ?)", i, entries.get(i).getFirst(), entries.get(i).getLast());
    }
    for (var one : words.entrySet()) {
      Words entry = one.getValue();
      sql.execute("insert into " + WORDS + " values (?, ?, ?, ?)", one.getKey(), entry.fingerprint(), entry.words(), entry.visited());
    }
    for (var shape : shapes.entrySet()) sql.execute("insert into " + SHAPES + " values (?, ?)", shape.getKey(), shape.getValue());
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Made made && tables.equals(made.tables) && checked.equals(made.checked) && entries.equals(made.entries)
        && words.equals(made.words) && shapes.equals(made.shapes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(tables, checked, entries, words, shapes);
  }

  /** Whether the record holds the words of each entry, as it has them, and no older version has visited. */
  boolean holdsWordsOf(List<Migrations.Entry> entries) {
    if (words.size() != entries.size()) return false;
    for (int i = 0; i < entries.size(); i++) {
      if (!new Words(entries.get(i).fingerprint(), entries.get(i).words(), false).equals(words.get(i))) return false;
    }
    return true;
  }

  boolean serves(String table) {
    return tables.containsKey(table) && tables.get(table).values().stream().anyMatch(Column::served);
  }
}
