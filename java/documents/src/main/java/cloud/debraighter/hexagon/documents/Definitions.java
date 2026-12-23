package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.Documents.Named;
import cloud.debraighter.hexagon.documents.Expression.Formatted;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;

/**
 * Reads a whole definition without its data: a branch that some data does not reach is read too. It refuses a
 * definition that computes, and, where the shape of the data is known, a path that the shape does not hold. It names
 * the place as the build does.
 */
final class Definitions {
  private static final Shape BAND = Shape.of(Map.of("title", Shape.VALUE));
  /** The marks of a header or a footer. They are no paths: only written just so do they stand for the page. */
  private static final List<String> MARKS = List.of("page", "pages");

  private Definitions() {}

  /** The shape that a path is read in, and around it what encloses it, such as the document around a row. */
  private record Known(Shape shape, Known parent, boolean band) {}

  /** @param shape what the data holds, or null where nothing says it */
  static void read(Map<String, Object> own, Map<String, Object> theme, Shape shape) {
    Known root = shape == null ? null : new Known(shape, null, false);
    Known band = shape == null ? null : new Known(BAND, root, true);
    Documents.at("title", () -> text(own.get("title") == null ? "" : own.get("title"), root));
    for (String key : List.of("header", "footer")) {
      Object given = (own.containsKey(key) ? own : theme).get(key);
      Documents.at(key, () -> {
        if (given instanceof Map<?, ?> map && (map.containsKey("first") || map.containsKey("rest"))) {
          strip(map.get("first") == null ? "" : map.get("first"), key, band);
          strip(map.get("rest") == null ? "" : map.get("rest"), key, band);
        } else if (given != null) {
          strip(given, key, band);
        }
        return null;
      });
    }
    blocks(own.get("body"), "body", root);
  }

  /** Reads one expression, and answers the shape of what it reads where that is one path. */
  private static Shape expression(Object source, Known known) {
    Formatted formatted = Expression.read(Values.text(source));
    if (known == null) return null;
    Shape last = null;
    for (String path : Expression.paths(formatted.expression())) last = shapeOf(path, known);
    return formatted.expression() instanceof Expression.Path ? last : Shape.VALUE;
  }

  private static Shape shapeOf(String path, Known known) {
    String[] names = path.split("\\.", -1);
    Known holder = known;
    while (holder != null && holder.shape().member(names[0]) == null) holder = holder.parent();
    Shape shape = holder == null ? null : holder.shape().member(names[0]);
    for (int i = 1; i < names.length && shape != null; i++) shape = shape.member(names[i]);
    if (shape == null) throw new IllegalArgumentException("\"" + path + "\" is not in the contract");
    return shape;
  }

  /** The scope of the rows of a list that an expression names. */
  private static Known rows(Object source, Known known) {
    Shape list = expression(source, known);
    if (known == null) return null;
    if (list.rows() == null) throw new IllegalArgumentException("\"" + Values.text(source) + "\" is not a list in the contract");
    return new Known(list.rows(), known, known.band());
  }

  private static Void text(Object template, Known known) {
    Matcher matcher = Documents.FILLED.matcher(Values.text(template));
    while (matcher.find()) {
      boolean mark = known != null && known.band() && MARKS.contains(matcher.group(1));
      if (!mark) expression(matcher.group(1), known);
    }
    return null;
  }

  private static void value(Object source, Known known) {
    if (Values.text(source).contains("{")) text(source, known);
    else expression(source, known);
  }

  private static void values(Object given, Known known) {
    if (given instanceof Map || given instanceof List) for (Named value : Documents.named(given)) value(value.source(), known);
  }

  private static void strip(Object given, String key, Known known) {
    if ("".equals(given)) return;
    if (Documents.parts(given).size() > 1) text(given, known);
    else blocks(given, key, known);
  }

  private static void blocks(Object body, String where, Known known) {
    List<?> items = body instanceof List<?> list ? list : java.util.Collections.singletonList(body);
    for (int i = 0; i < items.size(); i++) {
      Object item = items.get(i);
      String place = where + "[" + (i + 1) + "]";
      Documents.at(place, () -> block(item, place, known));
    }
  }

  private static Void block(Object given, String where, Known around) {
    if (given instanceof String text) return text(text, around);
    if (!(given instanceof Map<?, ?> map)) return null;
    Map<String, Object> item = Values.object(map);
    // What stands beside `each` is read once per row, so in the scope of a row.
    Known known = item.containsKey("each") ? rows(item.get("each"), around) : around;
    if (item.containsKey("if")) expression(item.get("if"), known);
    if (item.containsKey("text")) text(item.get("text"), known);
    if (item.containsKey("body")) blocks(item.get("body"), where + ".body", known);
    if (item.get("row") instanceof List<?> cells) for (int i = 0; i < cells.size(); i++) blocks(cells.get(i), where + ".row[" + (i + 1) + "]", known);
    values(item.get("fields"), known);
    if (!item.containsKey("table")) return null;
    values(item.get("columns"), rows(item.get("table"), known));
    if (item.containsKey("sum") && !(item.get("sum") instanceof List<?> none && none.isEmpty())) throw new IllegalArgumentException(Documents.CORE_SUM);
    if (item.get("totals") instanceof Map<?, ?> totals) for (Object total : totals.values()) value(total, known);
    return null;
  }
}
