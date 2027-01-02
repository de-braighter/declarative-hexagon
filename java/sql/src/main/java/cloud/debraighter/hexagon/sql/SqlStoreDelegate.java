package cloud.debraighter.hexagon.sql;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.DueItems;
import cloud.debraighter.hexagon.HistoryEntry;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.ItemFiles;
import cloud.debraighter.hexagon.ItemTable;
import cloud.debraighter.hexagon.Nested;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.QueryHook;
import cloud.debraighter.hexagon.Question;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import cloud.debraighter.hexagon.Storage;
import cloud.debraighter.hexagon.StoredSnapshot;
import cloud.debraighter.hexagon.Tags;
import cloud.debraighter.hexagon.Together;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;

/**
 * The driven adapter for every resource, speaking SQL: one table, one column per property. It expects its
 * table to be there, see {@link Storage}.
 */
public class SqlStoreDelegate extends Part implements StoredSnapshot.Reader, Question.Answers, DueItems, Together.Store, ItemFiles.Contents {
  /** @param type the type of the contract */
  private record Column(String name, String type) {}

  private static final String REVISION = quote(Resource.REVISION_COLUMN);
  private final DataSource dataSource;
  private final Dialect dialect;
  private final String table;
  private final boolean tracksRevision;
  private final ItemReferences references;
  private final Numbers numbers;
  /** The stores of the histories that tell of the changes of this one. */
  private final List<SqlStoreDelegate> histories;
  private final FileContents contents;
  /** The stores of the files that lie at the items of this one. */
  private final List<SqlStoreDelegate> filed;
  private final Map<String, Column> columns = new LinkedHashMap<>();

  public SqlStoreDelegate(Resource resource, DataSource dataSource) {
    super(resource, Hook.Layer.DRIVEN);
    Transactions connections = transactions(dataSource);
    this.dataSource = connections;
    this.dialect = Dialect.of(dataSource);
    this.references = new ItemReferences(resource, connections, dialect);
    this.numbers = new Numbers(resource, connections);
    this.histories = resource.histories().stream().map(history -> new SqlStoreDelegate(history, connections)).toList();
    this.contents = new FileContents(connections);
    this.filed = resource.filed().stream().map(files -> new SqlStoreDelegate(files, connections)).toList();
    this.table = resource.groups() == null ? quote(resource.table()) : GroupedTable.of(resource, dialect);
    this.tracksRevision = resource.tracksRevision();
    resource.stored().properties().forEach((property, schema) ->
        columns.put(property, new Column(
            quote(resource.columns().get(property)), Resource.type(schema))));
  }

  /** For a database that may belong to somebody else too: tables that are missing are made, and nothing is compared. */
  public static Aspect aspect(DataSource dataSource) {
    return aspect(dataSource, new MissingTables(dataSource));
  }

  /** @param storage what makes the tables that the stores expect */
  public static Aspect aspect(DataSource dataSource, Storage storage) {
    // One for all resources, since the writes of related ones wait for each other.
    Transactions connections = transactions(dataSource);
    return registry -> registry
        .driven(Registry.SQL, resource -> new SqlStoreDelegate(resource, connections), SqlStoreDelegate::check)
        .storage(Registry.SQL, storage);
  }

  private static Transactions transactions(DataSource dataSource) {
    return dataSource instanceof Transactions known ? known : new Transactions(dataSource);
  }

  /** What this store cannot keep, found without a connection. */
  private static List<String> check(Resource resource) {
    List<String> problems = new ArrayList<>();
    resource.properties().forEach((property, schema) -> {
      if (!Dialect.TYPES.contains(Resource.type(schema))) {
        problems.add("property '" + property + "' is not a string, integer, number, boolean, list or object");
      } else if (Nested.is(Resource.type(schema))) {
        oneSided(property, false, schema, resource.schema(), new HashSet<>(), problems);
      }
    });
    return problems;
  }

  /**
   * What is read-only or write-only is kept out of a request or an answer by its property, and never inside one.
   *
   * @param inside whether this is a part of the property and not the property itself
   */
  private static void oneSided(String where, boolean inside, JsonNode schema, JsonNode root, Set<Object> seen, List<String> problems) {
    if (!schema.isObject() || !seen.add(List.of(inside, schema))) return;
    for (String word : List.of("readOnly", "writeOnly")) {
      if (inside && schema.path(word).asBoolean()) problems.add("'" + where + "' must not be " + word + " inside a list or an object");
    }
    String reference = schema.path("$ref").asText();
    if (reference.startsWith("#/")) oneSided(where, inside, root.at(reference.substring(1)), root, seen, problems);
    for (String word : List.of("allOf", "anyOf", "oneOf")) {
      for (JsonNode one : schema.path(word)) oneSided(where, inside, one, root, seen, problems);
    }
    for (String word : List.of("if", "then", "else")) oneSided(where, inside, schema.path(word), root, seen, problems);
    schema.path("dependentSchemas").forEach(one -> oneSided(where, inside, one, root, seen, problems));
    oneSided(where + "[]", true, schema.path("contains"), root, seen, problems);
    oneSided(where + "[]", true, schema.path("items"), root, seen, problems);
    for (JsonNode one : schema.path("prefixItems")) oneSided(where + "[]", true, one, root, seen, problems);
    oneSided(where + ".*", true, schema.path("additionalProperties"), root, seen, problems);
    for (String word : List.of("properties", "patternProperties")) {
      schema.path(word).properties().forEach(one -> oneSided(where + "." + one.getKey(), true, one.getValue(), root, seen, problems));
    }
  }

  /** Two of these works never wait for each other's items, since one runs after the other. */
  @Override
  public <T> T together(Supplier<T> work) {
    return references.alone(work);
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    call.checkApproval(resource.managedOutputs());
    references.alone(() -> {
      requireSameAnswers(call);
      references.requireNamed(call.input(), null);
      numbers.give(call.input(), null);
      byte[] content = resource.files() == null ? null : resource.files().take(call.input());
      insert(call.input());
      if (content != null) contents.keep(call.input().path("id").asText(), content);
      tell(HistoryEntry.CREATE, null, call.input(), call.person());
      return null;
    });
    call.output(totalled(call.input()));
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    if (!tracksRevision) {
      call.output(find(call.input()).filter(item -> resource.shows(item, call.person())).map(this::totalled).orElse(null));
      return;
    }
    StoredSnapshot found = stored(call.input());
    if (found == null || !resource.shows(found.item(), call.person())) return;
    call.output(totalled(found.item()));
    call.revision(found.revision());
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    call.checkApproval(resource.managedOutputs());
    ObjectNode updated = references.alone(() -> updated(call));
    call.output(updated == null ? null : totalled(updated));
  }

  /** Ends the write if a rule would be told something else now, so that nothing is stored on what is no longer true. */
  private void requireSameAnswers(Call<ObjectNode, ObjectNode> call) {
    for (Question.Answered one : call.asked()) {
      if (!one.isStill(answer(one.question()))) throw Problem.conflict("What a rule has read of other items changed before the write");
    }
  }

  @Override
  public JsonNode answer(Question question) {
    return answer(question, resource.askable().get(question.of()));
  }

  @Override
  public List<String> due(List<String> states, String date, LocalDate latest, String behind, int limit) {
    String id = dialect.ordered(column("id"), "string");
    List<Object> values = new ArrayList<>(states);
    values.addAll(List.of(latest.toString(), behind, limit));
    String sql = "select " + column("id") + " from " + table
        + " where " + column(resource.state()) + " in (" + states.stream().map(state -> "?").collect(joining(", ")) + ")"
        + " and " + dialect.ordered(column(date), "string") + " <= ? and " + id + " > ?"
        + " order by " + id + " fetch next ? rows only";
    return query(sql, values, row -> row.getString(1));
  }

  /** Puts the totals into an item as they are now, after what is stored of it. */
  private ObjectNode totalled(ObjectNode item) {
    Map<String, Question> questions = resource.questions(item);
    item.remove(questions.keySet());
    questions.forEach((property, question) -> item.set(property, answer(question, resource.totalled().get(question.of()))));
    return item;
  }

  private JsonNode answer(Question question, ItemTable asked) {
    List<Object> values = new ArrayList<>();
    List<String> conditions = new ArrayList<>();
    for (Question.Condition condition : question.conditions()) {
      String type = asked.types().get(condition.property());
      String column = quote(asked.columns().get(condition.property()));
      boolean equal = condition.comparison() == Question.Comparison.IS;
      conditions.add((equal ? column : dialect.ordered(column, type)) + " " + condition.comparison().sql + " ?");
      values.add(condition.value().isNull() ? null : sqlValue(condition.value()));
    }
    if (question.except() != null) {
      conditions.add(quote(asked.columns().get("id")) + " <> ?");
      values.add(question.except());
    }
    String column = question.property() == null ? null : quote(asked.columns().get(question.property()));
    String measured = switch (question.measure()) {
      case VALUE -> column;
      case SUM -> "coalesce(sum(" + column + "), 0)";
      case COUNT -> "count(*)";
    };
    String sql = "select " + measured + " from " + quote(asked.table())
        + (conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions));
    return query(sql, values, row -> scalar(row.getObject(1))).stream().findFirst().orElse(null);
  }

  private static JsonNode scalar(Object value) {
    return switch (value) {
      case null -> JsonNodeFactory.instance.nullNode();
      case Boolean bool -> JsonNodeFactory.instance.booleanNode(bool);
      case Long number -> JsonNodeFactory.instance.numberNode(number.longValue());
      case BigDecimal number -> JsonNodeFactory.instance.numberNode(number);
      default -> JsonNodeFactory.instance.textNode(value.toString());
    };
  }

  /** The item as it is stored now, or null if there is none. */
  private ObjectNode updated(Call<ObjectNode, ObjectNode> call) {
    requireSameAnswers(call);
    boolean needsBefore = references.refers() || numbers.any() || !histories.isEmpty();
    ObjectNode before = needsBefore ? find(call.input().path("id").asText()).orElse(null) : null;
    if (before != null) {
      references.requireNamed(call.input(), before);
      numbers.give(call.input(), before);
    }
    boolean updated = write(call);
    if (!updated) refuse(call.expected(), call.input().path("id").asText());
    if (!updated && find(call.input().path("id").asText()).isPresent()) {
      throw Problem.conflict("The stored item changed before the write");
    }
    if (updated) tell(call.action() == null ? HistoryEntry.UPDATE : call.action(), before, call.input(), call.person());
    return updated ? call.input() : null;
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    references.alone(() -> {
      removeWithFiles(call);
      return null;
    });
  }

  /** Removes an item that nothing names. Its files go with it, or the item stays too. */
  private void removeWithFiles(Call<String, ObjectNode> call) {
    references.requireUnnamed(call.input());
    ObjectNode before = histories.isEmpty() ? null : find(call.input()).orElse(null);
    remove(call);
    if (resource.files() != null) contents.forget(call.input());
    if (before != null) tell(HistoryEntry.DELETE, before, null, call.person());
    for (SqlStoreDelegate files : filed) {
      String item = files.column(files.resource.files().property(ItemFiles.Word.ITEM));
      String sql = "select " + files.column("id") + " from " + files.table + " where " + item + " = ?";
      for (String file : query(sql, List.of(call.input()), row -> row.getString(1))) {
        files.removeWithFiles(Call.of(Operation.DELETE, file).person(call.person()));
      }
    }
  }

  @Override
  public byte[] content(String id) {
    return contents.of(id);
  }

  /**
   * Adds an entry to each history, or none if an update has changed nothing.
   *
   * @param before the item before the change, or null for a new one
   * @param after the item after the change, or null for one that is gone
   */
  private void tell(String what, ObjectNode before, ObjectNode after, Person person) {
    if (histories.isEmpty()) return;
    List<String> changed = after == null ? List.of() : HistoryEntry.changed(resource, before, after);
    if (before != null && after != null && changed.isEmpty()) return;
    for (SqlStoreDelegate history : histories) {
      history.insert(HistoryEntry.of(history.resource.history(), what, after == null ? before : after, changed, person));
    }
  }

  private void remove(Call<String, ObjectNode> call) {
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
    StoredSnapshot now = stored(id);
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
    remaining.properties().forEach(parameter -> addDefault(parameter.getKey(), parameter.getValue(), call.unseen(), add));
    if (resource.own() != null && resource.own().limits(call.person())) {
      add.add(column(resource.own().by()) + " = ?", call.person().id());
    }
    String from = " from " + table
        + (conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions));

    // Pages are only reliable if the order is unambiguous, so the id always has the last word.
    String order = " order by ";
    if (sort != null) {
      Column column = columns.get(SearchParameters.sortProperty(sort.asText()));
      order += dialect.sorted(column.name(), column.type(), sort.asText().startsWith("-")) + ", ";
    }
    order += dialect.sorted(column("id"), "string", false);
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
    items.forEach(this::totalled);
    call.output(new Page(items, total));
  }

  private void addDefault(String name, JsonNode value, Set<String> unseen, QueryHook.Conditions conditions) {
    if (name.equals(SearchParameters.TEXT)) {
      List<String> searched = SearchParameters.searchable(resource.properties()).stream().filter(property -> !unseen.contains(property)).toList();
      if (searched.isEmpty()) {
        conditions.add("1 = 0");
        return;
      }
      conditions.add(
          searched.stream().map(p -> "position(" + dialect.lower("?") + " in " + dialect.lower(column(p)) + ") > 0").collect(joining(" or ")),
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
    StoredSnapshot found = stored(id);
    return found == null ? null : new StoredSnapshot(totalled(found.item()), found.revision());
  }

  private StoredSnapshot stored(String id) {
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
        if (!columns.containsKey(property.getKey())) continue; // A total may have changed. That is no reason to refuse the write.
        boolean empty = property.getValue().isNull();
        sql += " and " + column(property.getKey()) + (empty ? " is null" : " = ?");
        if (!empty) values.add(sqlValue(property.getValue()));
      }
    }
    return execute(sql, values) > 0;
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
    return value.isContainerNode() ? Nested.text(value)
        : value.isBoolean() ? (Object) value.booleanValue()
        : value.isNumber() ? value.decimalValue()
        : value.asText();
  }

  private ObjectNode item(ResultSet row) throws SQLException {
    return item(resource, row);
  }

  static ObjectNode item(Resource resource, ResultSet row) throws SQLException {
    ObjectNode item = JsonNodeFactory.instance.objectNode();
    for (var entry : resource.columns().entrySet()) {
      Object value = row.getObject(entry.getValue());
      switch (value) {
        case null -> {} // an absent property and a null column are the same thing
        case Boolean bool -> item.put(entry.getKey(), bool);
        case Long number -> item.put(entry.getKey(), number);
        case BigDecimal number -> item.put(entry.getKey(), number);
        case String text when Nested.is(Resource.type(resource.properties().get(entry.getKey()))) ->
            item.set(entry.getKey(), Nested.value(text));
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
  static String quote(String name) {
    if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
      throw new IllegalArgumentException("'" + name + "' is not a valid table or column name");
    }
    return '"' + name + '"';
  }
}
