package cloud.debraighter.hexagon.sql;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Groups;
import cloud.debraighter.hexagon.ItemTable;
import cloud.debraighter.hexagon.Question;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The groups of the items of another table, in the place of a table of their own, so that a list asks them alike. */
final class GroupedTable {
  private GroupedTable() {}

  static String of(Resource resource, Dialect dialect) {
    Groups groups = resource.groups();
    ItemTable source = resource.totalled().get(groups.of());
    List<String> shown = new ArrayList<>();
    List<String> by = new ArrayList<>();
    List<String> id = new ArrayList<>();
    groups.by().forEach((property, key) -> {
      String sql = key(source, key);
      String name = column(resource, property);
      by.add(sql);
      shown.add(sql + " as " + name);
      id.add(idPart(name, source.types().get(key.property())));
    });
    var questions = groups.questions();
    questions.forEach((property, question) -> shown.add(measured(source, question) + " as " + column(resource, property)));
    // All totals ask with the same conditions.
    String where = questions.values().iterator().next().conditions().stream()
        .map(condition -> condition(source, condition, dialect)).collect(joining(" and "));
    String parts = "(select " + String.join(", ", shown) + " from " + SqlStoreDelegate.quote(source.table())
        + (where.isEmpty() ? "" : " where " + where) + " group by " + String.join(", ", by) + ") as parts";
    return "(select " + id.stream().collect(Collectors.joining(" || '|' || ")) + " as " + column(resource, "id") + ", parts.* from "
        + parts + ") as grouped";
  }

  private static String column(Resource resource, String property) {
    return SqlStoreDelegate.quote(resource.columns().getOrDefault(property, property));
  }

  private static String column(ItemTable source, String property) {
    return SqlStoreDelegate.quote(source.columns().get(property));
  }

  private static String measured(ItemTable source, Question question) {
    return question.measure() == Question.Measure.COUNT ? "count(*)" : "coalesce(sum(" + column(source, question.property()) + "), 0)";
  }

  /** The value as it is, or the period of a date: 2026, 2026-Q2 or 2026-05. */
  private static String key(ItemTable source, Groups.Key key) {
    String column = column(source, key.property());
    String month = "substring(" + column + ", 6, 2)";
    return switch (key.period()) {
      case null -> column;
      case YEAR -> "substring(" + column + ", 1, 4)";
      case MONTH -> "substring(" + column + ", 1, 7)";
      case QUARTER -> "substring(" + column + ", 1, 4) || case when " + month + " <= '03' then '-Q1' when " + month
          + " <= '06' then '-Q2' when " + month + " <= '09' then '-Q3' else '-Q4' end";
    };
  }

  /** One part of the id of a group. A tilde alone stands for no value. */
  private static String idPart(String name, String type) {
    String text = switch (type) {
      case "string" -> "replace(replace(" + name + ", '~', '~0'), '|', '~1')";
      // The databases do not agree on the letters of a truth value.
      case "boolean" -> "case " + name + " when true then 'true' when false then 'false' end";
      default -> "cast(" + name + " as varchar)";
    };
    return "coalesce(" + text + ", '~')";
  }

  /** The values come from the weave file alone, and never from a caller, so they stand in the statement itself. */
  private static String condition(ItemTable source, Question.Condition condition, Dialect dialect) {
    String column = column(source, condition.property());
    boolean equal = condition.comparison() == Question.Comparison.IS;
    return (equal ? column : dialect.ordered(column, source.types().get(condition.property()))) + " " + condition.comparison().sql + " "
        + literal(condition.value());
  }

  private static String literal(JsonNode value) {
    if (value.isNull()) return "null";
    if (value.isNumber()) return value.decimalValue().toString();
    return value.isBoolean() ? value.asText() : "'" + value.asText().replace("'", "''") + "'";
  }
}
