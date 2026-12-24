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

  /** These two take a value that is none; every other comparison needs a number or a text. */
  private static final List<String> TAKES_NO_VALUE = List.of("==", "!=");

  /**
   * The shape that a path is read in, and around it what encloses it, such as the document around a row.
   * {@code held} names the paths that an {@code if} around this place has asked for, so they hold a value here.
   */
  private record Known(Shape shape, Known parent, boolean band, List<String> held) {
    Known(Shape shape, Known parent, boolean band) {
      this(shape, parent, band, List.of());
    }

    /** The same scope inside a block that shows only if the path holds a value. */
    Known heldBy(String path) {
      return new Known(shape, parent, band, java.util.stream.Stream.concat(held.stream(), java.util.stream.Stream.of(path)).toList());
    }

    boolean holds(String path) {
      return held.contains(path) || (parent != null && parent.holds(path));
    }
  }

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
    judge(formatted.expression(), known);
    return formatted.expression() instanceof Expression.Path path ? shapeOf(path.path(), known) : Shape.VALUE;
  }

  /** Refuses a path that the shape does not hold, and a value that may be none where one is needed. */
  private static void judge(Expression expression, Known known) {
    if (expression instanceof Expression.Path path) shapeOf(path.path(), known);
    if (!(expression instanceof Expression.Binary binary)) return;
    judge(binary.left(), known);
    judge(binary.right(), known);
    if (TAKES_NO_VALUE.contains(binary.operator())) return;
    refuseAnAbsentOperand(binary.left(), binary, known);
    refuseAnAbsentOperand(binary.right(), binary, known);
  }

  /** The build would fail on data that holds no value there. */
  private static void refuseAnAbsentOperand(Expression operand, Expression whole, Known known) {
    if (!(operand instanceof Expression.Path path) || !shapeOf(path.path(), known).optional() || known.holds(path.path())) return;
    throw new IllegalArgumentException("\"" + Expression.shown(whole) + "\": \"" + path.path() + "\" may hold no value; "
        + "show the block only if it holds one, with if: " + path.path());
  }

  /** The scope of what a block shows: where its {@code if} asks for one path, that path holds a value there. */
  private static Known shownIf(Object condition, Known known) {
    expression(condition, known);
    boolean asksForOne = known != null && Expression.read(Values.text(condition)).expression() instanceof Expression.Path;
    return asksForOne ? known.heldBy(((Expression.Path) Expression.read(Values.text(condition)).expression()).path()) : known;
  }

  private static Shape shapeOf(String path, Known known) {
    String[] names = path.split("\\.", -1);
    Known holder = known;
    while (holder != null && holder.shape().member(names[0]) == null) holder = holder.parent();
    Shape shape = holder == null ? null : holder.shape().member(names[0]);
    for (int i = 1; i < names.length && shape != null; i++) shape = shape.member(names[i]);
    if (shape == null) throw new IllegalArgumentException("\"" + path + "\" is not in the shape of the data");
    return shape;
  }

  /** The scope of the rows of a list that an expression names. */
  private static Known rows(Object source, Known known) {
    Shape list = expression(source, known);
    if (known == null) return null;
    if (list.rows() == null) throw new IllegalArgumentException("\"" + Values.text(source) + "\" is not a list in the shape of the data");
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

  /** What a field, a column or a total shows. It is no text of the page, so {page} is a path here, as it is for the build. */
  private static void value(Object source, Known known) {
    if (!Values.text(source).contains("{")) {
      expression(source, known);
      return;
    }
    // A bracket that is never closed is a text, as the build shows it.
    Matcher matcher = Documents.FILLED.matcher(Values.text(source));
    while (matcher.find()) expression(matcher.group(1), known);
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
    Known row = item.containsKey("each") ? rows(item.get("each"), around) : around;
    Known known = item.containsKey("if") ? shownIf(item.get("if"), row) : row;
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
