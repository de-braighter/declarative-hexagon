package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.sql.Made.Column;
import cloud.debraighter.hexagon.sql.Made.Words;
import cloud.debraighter.hexagon.sql.Migrations.Entry;
import cloud.debraighter.hexagon.sql.Migrations.Place;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A start of an older version on a database in which entries have run that its file does not have (#100). It
 * changes no table: the tables stay those of the newer version. It only judges whether every entry it lacks leaves
 * its data readable and writable for it, and marks them, so that the next start of a newer version completes what
 * it writes.
 */
final class Visit {
  private static final String REVISION = Resource.REVISION_COLUMN;
  private static final JsonSchemaFactory SCHEMAS = JsonSchemaFactory.getInstance(VersionFlag.V202012);

  private final Sql sql;
  private final Made made;
  private final List<Resource> resources;
  private final Map<String, Map<String, String>> wanted;
  /** The entries that have run beyond the end of the file, by their position. */
  private final List<Integer> extra = new ArrayList<>();

  Visit(Sql sql, Made made, List<Entry> entries, List<Resource> resources) {
    this.sql = sql;
    this.made = made;
    this.resources = resources;
    this.wanted = Migrations.wanted(resources);
    for (int i = entries.size(); i < made.entries.size(); i++) extra.add(i);
  }

  /** Whether the file is the beginning of what has run, and shorter. */
  static boolean isVisit(Made made, List<Entry> entries) {
    if (made.tables.isEmpty() || made.entries.size() <= entries.size()) return false;
    for (int i = 0; i < entries.size(); i++) {
      if (!made.entries.get(i).equals(Change.ran(entries.get(i)))) return false;
    }
    return true;
  }

  /** Whether an instance of the same version has visited already, so this one changes nothing. */
  static boolean isSettled(Sql sql, Made made, List<Entry> entries, List<Resource> resources) throws SQLException {
    if (!isVisit(made, entries)) return false;
    Visit visit = new Visit(sql, made, entries, resources);
    return visit.isMarked() && !visit.completesOwn() && visit.problems().isEmpty();
  }

  /** Whether an even older version has marked entries that this version has, which it then completes first. */
  boolean completesOwn() {
    return made.words.entrySet().stream().anyMatch(one -> one.getValue().visited() && !extra.contains(one.getKey()));
  }

  boolean isMarked() {
    return extra.stream().allMatch(position -> made.words.containsKey(position) && made.words.get(position).visited());
  }

  /** Every reason why this version cannot start here: first those of the entries in their order, then those of the tables. */
  List<String> problems() throws SQLException {
    List<String> problems = new ArrayList<>();
    for (int position : extra) {
      String reason = reason(position);
      if (reason != null) {
        problems.add("migrations: '" + made.entries.get(position).getFirst() + "' has run in this database, and this version"
            + " does not have it. " + reason + ". Start a version that has it");
      }
    }
    for (var table : wanted.entrySet()) fits(table.getKey(), table.getValue(), problems);
    return problems;
  }

  /** Marks the entries that this version does not have, which is all a visit writes. */
  void mark() throws SQLException {
    for (int position : extra) {
      Words words = made.words.get(position);
      made.words.put(position, new Words(words.fingerprint(), words.words(), true));
    }
    made.write(sql);
  }

  String says() {
    return "This version does not have the migrations " + extra.stream().map(position -> "'" + made.entries.get(position).getFirst() + "'")
        .collect(Collectors.joining(", ")) + ". What it writes, the next start of a version with them completes";
  }

  // The entries.

  /** Every reason why the entry at the position closes the way back, joined, or null when it leaves it open. */
  private String reason(int position) {
    List<String> ran = made.entries.get(position);
    Words words = made.words.get(position);
    Entry entry = words == null ? null : Migrations.recorded(ran.getFirst(), ran.getLast(), words.words());
    if (entry == null) return "This version cannot read its words";
    List<String> reasons = new ArrayList<>();
    for (Place place : entry.rename().keySet()) reasons.add("It renames " + place);
    for (var fill : entry.fill().entrySet()) {
      if (knows(fill.getKey()) && !takes(fill.getKey(), fill.getValue())) {
        reasons.add("It fills " + fill.getKey() + " with " + Migrations.shown(fill.getValue()) + ", which this version does not take");
      }
    }
    for (Place place : entry.values().keySet()) {
      if (knows(place)) reasons.add("It replaces the values of " + place);
    }
    for (Place place : entry.drop()) {
      if (knows(place)) reasons.add("It drops " + place);
    }
    return reasons.isEmpty() ? null : String.join(". ", reasons);
  }


  /** Whether the contract of this version has the table, or the column, with the revision of a table that tracks it. */
  private boolean knows(Place place) {
    Map<String, String> columns = wanted.get(place.table());
    if (columns == null) return false;
    return place.column() == null || columns.containsKey(place.column()) || place.column().equals(REVISION) && tracks(place.table());
  }

  /** Whether every property of this version that the column holds takes the value. */
  private boolean takes(Place place, JsonNode value) {
    for (Resource resource : resources) {
      if (!resource.table().equals(place.table())) continue;
      for (var property : resource.properties().entrySet()) {
        if (place.column().equals(resource.columns().get(property.getKey())) && !takes(resource, property.getValue(), value)) {
          return false;
        }
      }
    }
    return true;
  }

  /** Judges the value as the rows are judged, with the references of the property resolvable in its contract. */
  private static boolean takes(Resource resource, JsonNode property, JsonNode value) {
    ObjectNode schema = property.isObject() ? ((ObjectNode) property).deepCopy() : JsonNodeFactory.instance.objectNode();
    schema.set("components", resource.schema().path("components"));
    return SCHEMAS.getSchema(schema, SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build()).validate(value).isEmpty();
  }

  private boolean tracks(String table) {
    return resources.stream().anyMatch(resource -> resource.table().equals(table) && resource.tracksRevision());
  }

  // The tables.

  private void fits(String table, Map<String, String> columns, List<String> problems) throws SQLException {
    Map<String, Column> there = made.tables.get(table);
    if (there == null) {
      problems.add("The table " + table + ", which this version needs, is not in the database");
      return;
    }
    for (var column : columns.entrySet()) fits(new Place(table, column.getKey()), column.getValue(), there, problems);
    Column revision = there.get(REVISION);
    boolean recorded = revision != null && revision.served();
    if (tracks(table) != recorded) {
      problems.add(recorded ? "The newer version tracks revisions in " + table + " and this one does not"
          : "This version tracks revisions in " + table + " and the newer one does not");
    }
    String id = resources.stream().filter(resource -> resource.table().equals(table)).findFirst().orElseThrow().columns().get("id");
    if (there.containsKey(id) && !sql.key(table).equals(id)) {
      problems.add("The ids of the table " + table + " stand in the column " + sql.key(table) + ", and this version looks for them in " + id);
    }
    Map<String, String> shapes = Shapes.of(resources);
    for (String column : columns.keySet()) {
      String place = table + "." + column;
      if (shapes.containsKey(place) && !shapes.get(place).equals(made.shapes.get(place))) {
        problems.add("The newer version says something else of what is inside " + place + ", which this version would rewrite as a whole");
      }
    }
  }

  private static void fits(Place place, String type, Map<String, Column> there, List<String> problems) {
    Column column = there.get(place.column());
    if (column == null) {
      problems.add("The column " + place + ", which this version needs, is not in the database");
    } else if (!column.type().equals(type)) {
      problems.add("The column " + place + " has the type " + column.type() + ", and this version needs " + type);
    } else if (!column.served()) {
      problems.add("The newer version no longer serves " + place + ", so its data may be old");
    }
  }
}
