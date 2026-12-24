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

  private static final String COLUMNS = Sql.name("__hexagon_columns");
  private static final String TABLES = Sql.name("__hexagon_tables");
  private static final String ENTRIES = Sql.name("__hexagon_migrations");

  final Map<String, Map<String, Column>> tables = new TreeMap<>();
  /** What the rows of a table were last checked against, by table. */
  final Map<String, String> checked = new HashMap<>();
  /** The entries of the migrations that have run: name and fingerprint. */
  final List<List<String>> entries = new ArrayList<>();

  static boolean exists(Sql sql) throws SQLException {
    return !sql.columns("__hexagon_migrations").isEmpty();
  }

  static void makeRecord(Sql sql) throws SQLException {
    sql.execute("create table if not exists " + COLUMNS + " (table_name varchar, column_name varchar, type varchar,"
        + " served boolean, primary key (table_name, column_name))");
    sql.execute("create table if not exists " + TABLES + " (table_name varchar primary key, checked varchar)");
    sql.execute("create table if not exists " + ENTRIES + " (position integer primary key, name varchar, fingerprint varchar)");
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
    return made;
  }

  void write(Sql sql) throws SQLException {
    for (String record : List.of(COLUMNS, TABLES, ENTRIES)) sql.execute("delete from " + record);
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
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Made made && tables.equals(made.tables) && checked.equals(made.checked) && entries.equals(made.entries);
  }

  @Override
  public int hashCode() {
    return Objects.hash(tables, checked, entries);
  }

  boolean serves(String table) {
    return tables.containsKey(table) && tables.get(table).values().stream().anyMatch(Column::served);
  }
}
