package cloud.debraighter.hexagon.sql;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.QueryHook;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import cloud.debraighter.hexagon.StoredSnapshot;
import cloud.debraighter.hexagon.Tags;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/** The driven adapter for every resource, speaking SQL: one table, one column per property. */
public class SqlStoreDelegate extends Part implements StoredSnapshot.Reader {
  private record Column(String name, String type) {}

  /** The column type of every type of the contract that this store can keep. */
  private static final Map<String, String> TYPES =
      Map.of("string", "varchar", "integer", "bigint", "number", "decfloat", "boolean", "boolean");
  private static final String REVISION = quote(Resource.REVISION_COLUMN);
  private final DataSource dataSource;
  private final String table;
  private final boolean tracksRevision;
  private final Map<String, Column> columns = new LinkedHashMap<>();

  public SqlStoreDelegate(Resource resource, DataSource dataSource) {
    super(resource, Hook.Layer.DRIVEN);
    this.dataSource = dataSource;
    this.table = quote(resource.table());
    this.tracksRevision = resource.tracksRevision();
    resource.properties().forEach((property, schema) ->
        columns.put(property, new Column(
            quote(resource.columns().get(property)), sqlType(property, schema))));
    createTable();
  }

  public static Aspect aspect(DataSource dataSource) {
    return registry -> registry.driven(Registry.SQL, resource -> new SqlStoreDelegate(resource, dataSource), SqlStoreDelegate::check);
  }

  /** What this store cannot keep, found without a connection. */
  private static List<String> check(Resource resource) {
    return resource.properties().entrySet().stream()
        .filter(property -> !TYPES.containsKey(Resource.type(property.getValue())))
        .map(property -> unsupported(property.getKey())).toList();
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    call.checkApproval(resource.managedOutputs());
    insert(call.input());
    call.output(call.input());
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    if (!tracksRevision) {
      call.output(find(call.input()).orElse(null));
      return;
    }
    StoredSnapshot found = snapshot(call.input());
    if (found == null) return;
    call.output(found.item());
    call.revision(found.revision());
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    call.checkApproval(resource.managedOutputs());
    boolean updated = write(call);
    if (!updated) refuse(call.expected(), call.input().path("id").asText());
    if (!updated && find(call.input().path("id").asText()).isPresent()) {
      throw Problem.conflict("The stored item changed before the write");
    }
    call.output(updated ? call.input() : null);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    List<Object> values = new ArrayList<>(List.of(call.input()));
    String sql = "delete from " + table + " where " + column("id") + " = ?" + revisionIn(call.expected(), values);
    if (execute(sql, values) == 0) refuse(call.expected(), call.input());
  }

  /** The condition that the row still has a revision the caller knows. */
  private static String revisionIn(Tags expected, List<Object> values) {
    if (expected == null || expected.any()) return "";
    if (expected.revisions().isEmpty()) return " and false";
    values.addAll(expected.revisions());
    return " and " + REVISION + " in (" + expected.revisions().stream().map(revision -> "?").collect(joining(", ")) + ")";
  }

  /** Nothing was written. This finds out why, and does not decide anything any more. */
  private void refuse(Tags expected, String id) {
    if (expected == null) return;
    StoredSnapshot now = snapshot(id);
    if (now == null) throw Problem.notFound(id);
    if (!expected.accept(now.revision())) throw Problem.changed();
  }

  @Override
  protected void list(Call<Query, Page> call) {
    ObjectNode remaining = call.input().parameters().deepCopy();
    JsonNode sort = remaining.remove(SearchParameters.SORT);
    JsonNode limit = remaining.remove(SearchParameters.LIMIT);
    JsonNode offset = remaining.remove(SearchParameters.OFFSET);
    if (limit != null && limit.asLong() < 0 || offset != null && offset.asLong() < 0) {
      throw Problem.invalid("limit and offset must not be negative");
    }

    List<String> conditions = new ArrayList<>();
    List<Object> values = new ArrayList<>();
    QueryHook.Conditions add = (sql, arguments) -> {
      conditions.add("(" + sql + ")");
      values.addAll(List.of(arguments));
    };
    if (resource.queryHook() != null) resource.queryHook().apply(remaining, add);
    remaining.properties().forEach(parameter -> addDefault(parameter.getKey(), parameter.getValue(), add));
    String from = " from " + table
        + (conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions));

    // Pages are only reliable if the order is unambiguous, so the id always has the last word.
    String order = " order by ";
    if (sort != null) {
      order += column(SearchParameters.sortProperty(sort.asText()))
          + (sort.asText().startsWith("-") ? " desc, " : ", ");
    }
    order += column("id");
    List<Object> pageValues = new ArrayList<>(values);
    String page = "";
    if (offset != null) {
      page += " offset ? rows";
      pageValues.add(offset.asLong());
    }
    if (limit != null) {
      page += " fetch next ? rows only";
      pageValues.add(limit.asLong());
    }
    List<ObjectNode> items = query("select *" + from + order + page, pageValues, this::item);
    long total = query("select count(*)" + from, values, row -> row.getLong(1)).getFirst();
    call.output(new Page(items, total));
  }

  private void addDefault(String name, JsonNode value, QueryHook.Conditions conditions) {
    if (name.equals(SearchParameters.TEXT)) {
      List<String> searched = SearchParameters.searchable(resource.properties());
      conditions.add(
          searched.stream().map(p -> "position(lower(?) in lower(" + column(p) + ")) > 0").collect(joining(" or ")),
          searched.stream().map(p -> value.asText()).toArray());
    } else if (columns.containsKey(name)) {
      conditions.add(column(name) + " = ?", sqlValue(value));
    } else {
      throw new IllegalStateException(resource.path() + ": no hook has handled the parameter '" + name + "'");
    }
  }

  private Optional<ObjectNode> find(String id) {
    String sql = "select * from " + table + " where " + column("id") + " = ?";
    return query(sql, List.of(id), this::item).stream().findFirst();
  }

  @Override
  public StoredSnapshot snapshot(String id) {
    if (!tracksRevision) throw new IllegalStateException("This store does not track revisions");
    String sql = "select * from " + table + " where " + column("id") + " = ?";
    return query(sql, List.of(id), row ->
        new StoredSnapshot(item(row), row.getString(Resource.REVISION_COLUMN))).stream().findFirst().orElse(null);
  }

  private void insert(ObjectNode item) {
    String names = columns.values().stream().map(Column::name).collect(joining(", "));
    String marks = columns.values().stream().map(c -> "?").collect(joining(", "));
    List<Object> values = values(item);
    if (tracksRevision) {
      names += ", " + REVISION;
      marks += ", ?";
      values.add(UUID.randomUUID().toString());
    }
    execute("insert into " + table + " (" + names + ") values (" + marks + ")", values);
  }

  private boolean write(Call<ObjectNode, ObjectNode> call) {
    ObjectNode item = call.input();
    String assignments = columns.values().stream().map(c -> c.name() + " = ?").collect(joining(", "));
    List<Object> values = values(item);
    if (tracksRevision) {
      assignments += ", " + REVISION + " = ?";
      values.add(UUID.randomUUID().toString());
    }
    values.add(item.path("id").asText());
    String sql = "update " + table + " set " + assignments + " where " + column("id") + " = ?";
    sql += revisionIn(call.expected(), values);
    if (call.stored() != null) {
      sql += " and " + REVISION + " is not distinct from ?";
      values.add(call.stored().revision());
    }
    if (call.unchanged() != null) {
      for (var property : call.unchanged().properties()) {
        boolean empty = property.getValue().isNull();
        sql += " and " + column(property.getKey()) + (empty ? " is null" : " = ?");
        if (!empty) values.add(sqlValue(property.getValue()));
      }
    }
    return execute(sql, values) > 0;
  }

  /** Convenient for an example. A real application would use migrations. */
  private void createTable() {
    String definitions = columns.values().stream().map(c -> c.name() + " " + c.type()).collect(joining(", "));
    execute(
        "create table if not exists " + table + " (" + definitions + ", primary key (" + column("id") + "))",
        List.of());
    if (tracksRevision) {
      execute("alter table " + table + " add column if not exists " + REVISION + " varchar", List.of());
      // Rows from before have no revision yet, and a caller could not name them.
      execute("update " + table + " set " + REVISION + " = '0' where " + REVISION + " is null", List.of());
    }
  }

  private List<Object> values(ObjectNode row) {
    List<Object> values = new ArrayList<>();
    for (String property : columns.keySet()) {
      JsonNode value = row.path(property);
      values.add(value.isMissingNode() || value.isNull() ? null : sqlValue(value));
    }
    return values;
  }

  private static Object sqlValue(JsonNode value) {
    return value.isBoolean() ? (Object) value.booleanValue()
        : value.isNumber() ? value.decimalValue()
        : value.asText();
  }

  private ObjectNode item(ResultSet row) throws SQLException {
    ObjectNode item = JsonNodeFactory.instance.objectNode();
    for (var entry : columns.entrySet()) {
      Object value = row.getObject(entry.getValue().name().replace("\"", ""));
      switch (value) {
        case null -> {} // an absent property and a null column are the same thing
        case Boolean bool -> item.put(entry.getKey(), bool);
        case Long number -> item.put(entry.getKey(), number);
        case BigDecimal number -> item.put(entry.getKey(), number);
        default -> item.put(entry.getKey(), value.toString());
      }
    }
    return item;
  }

  @FunctionalInterface
  private interface RowReader<T> {
    T read(ResultSet row) throws SQLException;
  }

  private <T> List<T> query(String sql, List<Object> parameters, RowReader<T> reader) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = prepare(connection, sql, parameters);
        ResultSet rows = statement.executeQuery()) {
      List<T> results = new ArrayList<>();
      while (rows.next()) results.add(reader.read(rows));
      return results;
    } catch (SQLException e) {
      throw failure(e);
    }
  }

  private int execute(String sql, List<Object> parameters) {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = prepare(connection, sql, parameters)) {
      return statement.executeUpdate();
    } catch (SQLException e) {
      throw failure(e);
    }
  }

  /** SQL states of class 22 mean that a value does not fit, for example a number with too many digits. */
  private RuntimeException failure(SQLException e) {
    return e.getSQLState() != null && e.getSQLState().startsWith("22")
        ? Problem.invalid("A value is out of range")
        : new IllegalStateException(resource.path() + ": " + e.getMessage(), e);
  }

  private static PreparedStatement prepare(Connection connection, String sql, List<Object> parameters)
      throws SQLException {
    PreparedStatement statement = connection.prepareStatement(sql);
    for (int i = 0; i < parameters.size(); i++) statement.setObject(i + 1, parameters.get(i));
    return statement;
  }

  private String column(String property) {
    return columns.get(property).name();
  }

  /** Names cannot be bound as parameters, so only plain identifiers are accepted. */
  private static String quote(String name) {
    if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
      throw new IllegalArgumentException("'" + name + "' is not a valid table or column name");
    }
    return '"' + name + '"';
  }

  private static String sqlType(String property, ObjectNode schema) {
    String type = TYPES.get(Resource.type(schema));
    if (type == null) throw new IllegalArgumentException(unsupported(property));
    return type;
  }

  private static String unsupported(String property) {
    return "property '" + property + "' is not a string, integer, number or boolean";
  }
}
