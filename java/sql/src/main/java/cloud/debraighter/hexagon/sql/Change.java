package cloud.debraighter.hexagon.sql;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.sql.Made.Column;
import cloud.debraighter.hexagon.sql.Migrations.Entry;
import cloud.debraighter.hexagon.sql.Migrations.Place;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Brings the tables from what the last start has made to what the contract asks for now. First the
 * entries of the migrations run, then comes what needs no word. What nobody can know is a problem.
 */
final class Change {
  private static final String REVISION = Resource.REVISION_COLUMN;
  /** Without these an item is not what the contract promises. Rows that break another limit are only reported. */
  private static final Set<String> NEEDED = Set.of("required", "enum", "const", "type");
  private static final int ROWS_AT_ONCE = 500;

  private final Sql sql;
  private final Made made;
  private final List<Resource> resources;
  private final Map<String, Map<String, String>> wanted;
  private final List<String> problems;
  private final Consumer<String> says;
  /** What an entry of this start keeps. It is no rename, and what comes back is meant to. */
  private final Set<Place> kept = new HashSet<>();
  /** The tables whose items look different from before. */
  private final Set<String> changed = new HashSet<>();

  Change(Sql sql, Made made, List<Resource> resources, List<String> problems, Consumer<String> says) {
    this.sql = sql;
    this.made = made;
    this.resources = resources;
    this.wanted = Migrations.wanted(resources);
    this.problems = problems;
    this.says = says;
  }

  /** Whether the database is already what the contract and the migrations ask for. */
  static boolean settled(Made made, List<Entry> entries, List<Resource> resources) {
    var wanted = Migrations.wanted(resources);
    return !made.tables.isEmpty() && made.entries.equals(entries.stream().map(Change::ran).toList()) && made.holdsWordsOf(entries)
        && made.shapes.equals(Shapes.of(resources))
        && made.tables.entrySet().stream().allMatch(table -> served(table.getValue())
            .equals(columns(resources, wanted, table.getKey())))
        && wanted.keySet().stream().allMatch(table -> check(resources, table).equals(made.checked.get(table)));
  }

  static List<String> ran(Entry entry) {
    return List.of(entry.name(), entry.fingerprint());
  }

  private static Map<String, String> served(Map<String, Column> columns) {
    Map<String, String> types = new TreeMap<>();
    columns.forEach((name, column) -> {
      if (column.served()) types.put(name, column.type());
    });
    return types;
  }

  /** What the contract asks of one table, with the column for the revision. */
  private static Map<String, String> columns(List<Resource> resources, Map<String, Map<String, String>> wanted, String table) {
    Map<String, String> columns = new TreeMap<>(wanted.getOrDefault(table, Map.of()));
    if (tracksRevision(resources, table)) columns.put(REVISION, "string");
    return columns;
  }

  private static boolean tracksRevision(List<Resource> resources, String table) {
    return resources.stream().anyMatch(resource -> resource.table().equals(table) && resource.tracksRevision());
  }

  /** Changes as soon as the contract asks something else of the rows of a table. */
  static String check(List<Resource> resources, String table) {
    return Migrations.fingerprint(resources.stream().filter(resource -> resource.table().equals(table))
        .map(resource -> resource.columns() + " " + resource.schema()).collect(joining("\n")));
  }

  void run(List<Entry> entries) throws SQLException {
    if (made.tables.isEmpty()) {
      begin();
    } else {
      List<Entry> open = open(entries);
      nothingRemovedByHand();
      if (!problems.isEmpty()) return;
      boolean completes = complete(entries);
      if (!problems.isEmpty()) return;
      for (Entry entry : open) {
        apply(entry);
        if (!problems.isEmpty()) return;
      }
      follow();
      if (!problems.isEmpty()) return;
      if (completes) giveEveryDefault();
      for (String table : changed) {
        if (made.tables.get(table).containsKey(REVISION)) sql.renewRevisions(table, REVISION);
      }
      for (Resource resource : resources) {
        boolean known = check(resources, resource.table()).equals(made.checked.get(resource.table()));
        if (!known || changed.contains(resource.table())) checkRows(resource);
      }
    }
    if (!problems.isEmpty()) return;
    for (String table : wanted.keySet()) made.checked.put(table, check(resources, table));
    made.entries.clear();
    entries.forEach(entry -> made.entries.add(ran(entry)));
    made.shapes.clear();
    made.shapes.putAll(Shapes.of(resources));
    made.words.clear();
    for (int i = 0; i < entries.size(); i++) {
      made.words.put(i, new Made.Words(entries.get(i).fingerprint(), entries.get(i).words(), false));
    }
    made.write(sql);
  }

  /**
   * Completes what an older version has written since the entries that it did not have, see #100: each column gets
   * the value that the fills of those entries promise, where it has none.
   *
   * @return whether an older version has visited
   */
  private boolean complete(List<Entry> entries) throws SQLException {
    Map<Place, JsonNode> folded = new LinkedHashMap<>();
    boolean visited = false;
    for (var one : made.words.entrySet()) {
      if (!one.getValue().visited() || one.getKey() >= entries.size()) continue;
      visited = true;
      fold(entries.get(one.getKey()), folded);
    }
    if (!visited) return false;
    for (var one : folded.entrySet()) {
      if (has(one.getKey())) fill(one.getKey(), one.getValue());
    }
    // The older version may have written any table, so every item is read again and every revision renewed.
    changed.addAll(made.tables.keySet());
    return true;
  }

  /**
   * Completes, in a start that is itself a visit, what an even older version wrote since the entries that this version
   * has: as {@link #run} does, but it changes no table, and the entries beyond its file stay as they are.
   */
  void completeVisits(List<Entry> entries) throws SQLException {
    if (!complete(entries) || !problems.isEmpty()) return;
    giveEveryDefault();
    for (String table : changed) {
      if (made.tables.get(table).containsKey(REVISION)) sql.renewRevisions(table, REVISION);
    }
    for (int i = 0; i < entries.size(); i++) {
      made.words.put(i, new Made.Words(entries.get(i).fingerprint(), entries.get(i).words(), false));
    }
    made.write(sql);
  }

  /** The value that a column has after the entry, where an earlier fill gave it one: a later word, or none after a drop. */
  private static void fold(Entry entry, Map<Place, JsonNode> folded) {
    entry.fill().forEach(folded::putIfAbsent);
    entry.values().forEach((place, texts) -> {
      JsonNode value = folded.get(place);
      if (value != null && value.isTextual() && texts.containsKey(value.asText())) {
        folded.put(place, TextNode.valueOf(texts.get(value.asText())));
      }
    });
    for (Place place : entry.drop()) {
      folded.keySet().removeIf(filled -> filled.equals(place) || place.column() == null && filled.table().equals(place.table()));
    }
  }

  /** What is required and has a default is never missing in an item, also not in one that an older version wrote. */
  private void giveEveryDefault() throws SQLException {
    for (var table : wanted.entrySet()) {
      for (String column : table.getValue().keySet()) giveDefault(new Place(table.getKey(), column));
    }
  }

  /** Reads every item once, as after a change of the contract. */
  void checkEveryRow() throws SQLException {
    for (Resource resource : resources) checkRows(resource);
  }

  /** A new database gets the tables of today, so nothing has happened to its data yet. */
  private void begin() throws SQLException {
    for (String table : wanted.keySet()) {
      if (!sql.columns(table).isEmpty()) {
        problems.add("The table '" + table + "' is there already, and not made by this application. Give the application a"
            + " database or a schema of its own, or another name for the table in the weave file");
      }
    }
    if (!problems.isEmpty()) return;
    for (String table : wanted.keySet()) makeTable(table);
  }

  private void makeTable(String table) throws SQLException {
    Map<String, String> columns = columns(resources, wanted, table);
    String id = resources.stream().filter(resource -> resource.table().equals(table)).findFirst().orElseThrow().columns().get("id");
    sql.makeTable(table, columns, id);
    Map<String, Column> now = new TreeMap<>();
    columns.forEach((column, type) -> now.put(column, new Column(type, true)));
    made.tables.put(table, now);
  }

  /** The entries that have not run yet. Those that have must be the beginning of the file, word by word. */
  private List<Entry> open(List<Entry> entries) {
    for (int i = 0; i < made.entries.size(); i++) {
      List<String> ran = made.entries.get(i);
      if (i >= entries.size()) {
        problems.add("migrations: '" + ran.getFirst() + "' has run in this database, and the file does not have it."
            + " Is this an older version of the application?");
        return List.of();
      }
      if (!ran.equals(ran(entries.get(i)))) {
        problems.add("migrations: '" + ran.getFirst() + "' has run in this database, and the file now has '" + entries.get(i).name()
            + "' or other words in its place. What has run must stay, and a new entry stands at the end");
        return List.of();
      }
    }
    return entries.subList(made.entries.size(), entries.size());
  }

  private void nothingRemovedByHand() throws SQLException {
    for (var table : made.tables.entrySet()) {
      List<String> there = sql.columns(table.getKey());
      for (String column : table.getValue().keySet()) {
        if (!there.contains(column)) {
          problems.add("The column " + table.getKey() + "." + column + " was made by this application, and somebody has removed it");
        }
      }
    }
  }

  // The entries. What an entry names and this database does not have is skipped, because the database
  // may come from a version before it.

  private void apply(Entry entry) throws SQLException {
    renameTables(entry);
    renameColumns(entry);
    if (!problems.isEmpty()) return;
    for (var one : entry.fill().entrySet()) fill(one.getKey(), one.getValue());
    for (var one : entry.values().entrySet()) {
      Place place = one.getKey();
      if (has(place) && sql.replace(place.table(), place.column(), one.getValue()) > 0) changed.add(place.table());
    }
    for (Place place : entry.drop()) {
      if (!has(place)) continue;
      sql.drop(place.table(), place.column());
      if (place.column() == null) {
        made.tables.remove(place.table());
        changed.remove(place.table());
      } else {
        made.tables.get(place.table()).remove(place.column());
        changed.add(place.table());
      }
    }
    kept.addAll(entry.keep());
    says.accept("Migration '" + entry.name() + "' has run");
  }

  private boolean has(Place place) {
    Map<String, Column> table = made.tables.get(place.table());
    return table != null && (place.column() == null || table.containsKey(place.column()));
  }

  /** An empty place is not in the way of a new name. A version that this database has never seen may have given it up. */
  private void renameTables(Entry entry) throws SQLException {
    Map<String, String> names = new LinkedHashMap<>();
    entry.rename().forEach((place, name) -> {
      if (place.column() == null && has(place)) names.put(place.table(), name);
    });
    for (String name : names.values()) {
      if (made.tables.containsKey(name) && !names.containsKey(name) && sql.rows(name) == 0) {
        sql.drop(name, null);
        made.tables.remove(name);
      }
    }
    if (taken(names, made.tables.keySet(), "table ")) return;
    Map<String, Map<String, Column>> moved = new TreeMap<>();
    Set<String> marked = new HashSet<>();
    for (String old : names.keySet()) sql.renameTable(old, passing(old));
    for (var name : names.entrySet()) {
      sql.renameTable(passing(name.getKey()), name.getValue());
      // Who names what the contract no longer knew wants it back.
      if (!made.serves(name.getKey())) kept.add(new Place(name.getValue(), null));
      moved.put(name.getValue(), made.tables.remove(name.getKey()));
      if (changed.remove(name.getKey())) marked.add(name.getValue());
    }
    changed.addAll(marked); // two tables may have changed places
    made.tables.putAll(moved);
  }

  private void renameColumns(Entry entry) throws SQLException {
    Map<String, Map<String, String>> byTable = new TreeMap<>();
    entry.rename().forEach((place, name) -> {
      if (place.column() != null && has(place)) {
        byTable.computeIfAbsent(place.table(), table -> new LinkedHashMap<>()).put(place.column(), name);
      }
    });
    for (var table : byTable.entrySet()) {
      Map<String, Column> columns = made.tables.get(table.getKey());
      Map<String, String> names = table.getValue();
      for (String name : names.values()) {
        if (columns.containsKey(name) && !names.containsKey(name) && !name.equals(sql.key(table.getKey()))
            && sql.rows(table.getKey(), name) == 0) {
          sql.drop(table.getKey(), name);
          columns.remove(name);
        }
      }
      if (taken(names, columns.keySet(), "column " + table.getKey() + ".")) return;
      Map<String, Column> moved = new TreeMap<>();
      for (String old : names.keySet()) sql.renameColumn(table.getKey(), old, passing(old));
      for (var name : names.entrySet()) {
        sql.renameColumn(table.getKey(), passing(name.getKey()), name.getValue());
        moved.put(name.getValue(), new Column(columns.remove(name.getKey()).type(), true)); // wanted back, if it was gone
      }
      columns.putAll(moved);
      changed.add(table.getKey());
    }
  }

  /** Every name goes by way of another one, so that two may change places. */
  private static String passing(String name) {
    return "__hexagon_" + Migrations.fingerprint(name).substring(0, 16);
  }

  private boolean taken(Map<String, String> names, Set<String> there, String what) {
    List<String> taken = names.values().stream().filter(name -> there.contains(name) && !names.containsKey(name)).toList();
    taken.forEach(name -> problems.add("migrations: the " + what + name + " is there already. An entry before has to rename or drop it"));
    return !taken.isEmpty();
  }

  private void fill(Place place, JsonNode value) throws SQLException {
    Map<String, Column> columns = made.tables.get(place.table());
    if (columns == null) return;
    String type = Migrations.type(value);
    Column column = columns.get(place.column());
    if (column != null && !column.served() && !place.column().equals(sql.key(place.table())) && sql.rows(place.table(), place.column()) == 0) {
      // It is empty and from before, so nothing of it counts, also not its type.
      sql.drop(place.table(), place.column());
      column = null;
    }
    if (column == null) {
      // In a table that was given up, the question is still about the whole table.
      boolean serves = made.serves(place.table());
      sql.makeColumn(place.table(), place.column(), type);
      columns.put(place.column(), new Column(type, serves));
    } else if (column.type().equals("integer") && type.equals("number")) {
      // A version that this database has never seen may have made it wider. Otherwise the contract says so later.
      sql.widen(place.table(), place.column());
      columns.put(place.column(), new Column(type, column.served()));
    } else if (!Migrations.fits(type, column.type())) {
      problems.add("migrations: " + place + " has the type " + column.type() + ", and '" + Migrations.shown(value) + "' has the type " + type);
      return;
    }
    if (sql.fill(place.table(), place.column(), Sql.value(type, value)) > 0) changed.add(place.table());
  }

  // What needs no word, and what needs one but has none.

  private void follow() throws SQLException {
    List<String> gone = new ArrayList<>();
    List<String> fresh = new ArrayList<>();
    for (String table : made.tables.keySet()) {
      if (!wanted.containsKey(table) && made.serves(table) && !kept.contains(new Place(table, null)) && sql.rows(table) > 0) gone.add(table);
    }
    for (String table : wanted.keySet()) {
      if (!made.tables.containsKey(table)) {
        fresh.add(table);
      } else if (!made.serves(table)) {
        long rows = sql.rows(table);
        if (rows == 0) fresh.add(table);
        else returns(new Place(table, null), rows);
      }
    }
    if (ambiguous("table", gone, fresh)) return;
    for (String table : fresh) if (!made.tables.containsKey(table)) makeTable(table);
    for (var table : made.tables.entrySet()) {
      if (wanted.containsKey(table.getKey())) {
        followColumns(table.getKey(), table.getValue());
      } else if (made.serves(table.getKey())) {
        says.accept("The contract no longer knows the table '" + table.getKey() + "'. Its data stays in the database");
        table.getValue().replaceAll((name, column) -> new Column(column.type(), false));
      }
    }
  }

  private void followColumns(String table, Map<String, Column> columns) throws SQLException {
    Map<String, String> now = columns(resources, wanted, table);
    List<String> gone = new ArrayList<>();
    List<String> fresh = new ArrayList<>();
    for (var column : columns.entrySet()) {
      Place place = new Place(table, column.getKey());
      if (now.containsKey(place.column()) || !column.getValue().served() || place.column().equals(REVISION)) continue;
      long rows = sql.rows(table, place.column());
      if (rows > 0 && !kept.contains(place)) gone.add(place.toString());
      if (rows > 0) says.accept("The contract no longer knows the column " + place + ". Its data stays in the database");
    }
    for (String column : now.keySet()) {
      if (column.equals(REVISION)) continue;
      boolean empty = !columns.containsKey(column) || !columns.get(column).served() && sql.rows(table, column) == 0;
      if (empty) fresh.add(table + "." + column);
    }
    if (ambiguous("column", gone, fresh)) return;
    String id = resources.stream().filter(resource -> resource.table().equals(table)).findFirst().orElseThrow().columns().get("id");
    if (!sql.key(table).equals(id)) {
      if (sql.rows(table) == 0) {
        sql.drop(table, null);
        makeTable(table);
      } else {
        problems.add("The ids of the table '" + table + "' stand in the column " + sql.key(table) + ", and the contract looks for them in "
            + id + ". Write a rename into the migrations: { rename: { " + table + "." + sql.key(table) + ": " + id + " } }");
      }
      return;
    }

    for (var column : now.entrySet()) followColumn(new Place(table, column.getKey()), column.getValue(), columns);
    columns.replaceAll((name, column) -> new Column(column.type(), now.containsKey(name)));
  }

  private void followColumn(Place place, String type, Map<String, Column> columns) throws SQLException {
    Column before = columns.get(place.column());
    boolean revision = place.column().equals(REVISION);
    if (before != null && !before.served() && !revision) {
      long rows = sql.rows(place.table(), place.column());
      if (returns(place, rows)) return;
      if (rows > 0) changed.add(place.table()); // nobody has seen it in the item meanwhile
      // An empty column's type is free. One that holds what a keep kept keeps its type, see the refusal below.
      if (rows == 0 && !before.type().equals(type)) {
        sql.drop(place.table(), place.column());
        columns.remove(place.column());
        before = null;
      }
    }
    if (before == null) {
      sql.makeColumn(place.table(), place.column(), type);
      columns.put(place.column(), new Column(type, true));
    } else if (before.type().equals("integer") && type.equals("number")) {
      sql.widen(place.table(), place.column());
      columns.put(place.column(), new Column(type, true));
    } else if (!before.type().equals(type)) {
      problems.add("The column " + place + " has the type " + before.type() + ", and the contract asks for " + type
          + ". A property with a new name can have the new type");
      return;
    }
    // While nobody kept the revisions up, items may have changed under the old ones.
    if (revision && (before == null || !before.served())) changed.add(place.table());
    if (!revision && (before == null || !before.served())) giveDefault(place);
  }

  /** What is required and has a default is never missing in a new item, so it is not in an old one either. */
  private void giveDefault(Place place) throws SQLException {
    for (Resource resource : resources) {
      if (!resource.table().equals(place.table())) continue;
      for (JsonNode required : resource.schema().path("required")) {
        String property = required.asText();
        JsonNode value = resource.properties().containsKey(property) ? resource.properties().get(property).get("default") : null;
        if (value == null || value.isNull() || !place.column().equals(resource.columns().get(property))) continue;
        if (sql.fill(place.table(), place.column(), Sql.value(Resource.type(resource.properties().get(property)), value)) > 0) {
          changed.add(place.table());
        }
      }
    }
  }

  /** Data from an earlier life of a name may be of another kind, or not meant for the people of today. */
  private boolean returns(Place place, long rows) {
    if (rows == 0 || kept.contains(place) || kept.contains(new Place(place.table(), null))) return false;
    problems.add("The contract knows " + place + " again, and the database still holds " + rows(rows)
        + " from before. Write into the migrations whether to drop or to keep them: { drop: [" + place + "] } or { keep: [" + place + "] }");
    return true;
  }

  private boolean ambiguous(String what, List<String> gone, List<String> fresh) {
    if (gone.isEmpty() || fresh.isEmpty()) return false;
    problems.add("The contract no longer knows the " + what + " " + String.join(", ", gone) + ", which holds data, and asks for "
        + String.join(", ", fresh) + ". Write into the migrations whether this is a rename: { rename: { " + gone.getFirst() + ": "
        + Place.of(fresh.getFirst()).last() + " } } or { keep: [" + String.join(", ", gone) + "] }");
    return true;
  }

  private static String rows(long rows) {
    return rows == 1 ? "1 row" : rows + " rows";
  }

  /** An empty column of a property that has to be there says null, if the contract allows that. */
  private static ObjectNode item(Resource resource, ResultSet row) throws SQLException {
    ObjectNode item = SqlStoreDelegate.item(resource, row);
    for (JsonNode required : resource.schema().path("required")) {
      JsonNode property = resource.properties().get(required.asText());
      if (property == null || item.has(required.asText())) continue;
      for (JsonNode type : property.path("type")) if (type.asText().equals("null")) item.putNull(required.asText());
    }
    return item;
  }

  /** Reads every item once and compares it with the contract. */
  private void checkRows(Resource resource) throws SQLException {
    JsonSchema schema = JsonSchemaFactory.getInstance(VersionFlag.V202012)
        .getSchema(resource.schema(), SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build());
    Map<String, Integer> needed = new TreeMap<>();
    Map<String, Integer> inside = new TreeMap<>();
    Map<String, Integer> others = new TreeMap<>();
    try (var statement = sql.connection().createStatement()) {
      statement.setFetchSize(ROWS_AT_ONCE);
      try (var rows = statement.executeQuery("select * from " + Sql.name(resource.table()))) {
        while (rows.next()) {
          Set<String> told = new HashSet<>();
          for (ValidationMessage mistake : schema.validate(item(resource, rows))) {
            // Which entry of a list it is differs from row to row.
            String says = mistake.getMessage().replaceAll("(?<=/)\\d+(?=[/:])", "*");
            if (!told.add(says)) continue;
            (!NEEDED.contains(mistake.getType()) ? others : isInside(mistake) ? inside : needed).merge(says, 1, Integer::sum);
          }
        }
      }
    }
    others.forEach((mistake, count) -> says.accept(resource.path() + ": " + rows(count) + " in the database: " + mistake));
    needed.forEach((mistake, count) -> problems.add(resource.path() + ": " + rows(count) + " in the database: " + mistake
        + ". An entry of the migrations can fill what is missing and replace values"));
    inside.forEach((mistake, count) -> problems.add(resource.path() + ": " + rows(count) + " in the database: " + mistake
        + ". No entry of the migrations reaches inside a list or an object. Change these items with the contract from before"));
  }

  private static boolean isInside(ValidationMessage mistake) {
    return mistake.getInstanceLocation().getNameCount() + (mistake.getProperty() == null ? 0 : 1) > 1;
  }
}
