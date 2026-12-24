package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.Expression.Formatted;
import cloud.debraighter.hexagon.documents.Expression.Scope;
import cloud.debraighter.hexagon.documents.Values.Cell;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the neutral model of a document from a definition, an item and a theme. The definition has the form of
 * schema/document.schema.json, and the model is the value that schema/document-model.schema.json describes: maps, lists, texts,
 * Doubles and Booleans, ready to be written as JSON. A renderer reads nothing else.
 *
 * <p>Only the core of a definition is built: structure, paths, formats and comparisons. A definition that computes
 * a value is refused with its place, since a rule computes here.
 */
public final class Documents {
  private static final List<String> LAYOUT = List.of("page", "header", "footer");
  private static final List<String> SIGNS = List.of("group", "decimal");
  private static final List<String> KINDS = List.of("text", "fields", "table", "row", "body");
  private static final List<String> ALIGNS = List.of("left", "center", "right");
  private static final String DEFAULT_FOOTER = "| {page} / {pages}";
  private static final Pattern PLACED = Pattern.compile("^(body|header|footer)\\b");
  static final Pattern FILLED = Pattern.compile("\\{([^}]*)\\}");
  private static final Pattern INLINE = Pattern.compile("\\{[^}]*\\}|\\*\\*|\\*");
  /** Past the last closing bracket a line holds no placeholder, only marks of a look and words. */
  private static final Pattern LOOK = Pattern.compile("\\*\\*|\\*");
  /** What a line may hold: every sign but those that end a line for the reference. */
  private static final String IN_LINE = "[^\\n\\r\\u2028\\u2029]";
  private static final Pattern HEADING = Pattern.compile("^(#{1,3}) (" + IN_LINE + "+)$");
  private static final Pattern WHOLE_NUMBER = Pattern.compile("0|[1-9]\\d*");
  static final String CORE_SUM = "sum: the core computes no value, so the data must hold the total; name it in totals";
  private static final List<String> TEXTS = List.of("group", "decimal", "font", "color", "locale", "currency", "total");
  /** The font sizes in points that a page can still set. */
  private static final double SMALLEST_SIZE = 4;
  private static final double LARGEST_SIZE = 72;
  /** Width and height in mm. */
  private static final Map<String, double[]> PAPER = Map.of("A4", new double[] {210, 297}, "LETTER", new double[] {215.9, 279.4});
  private static final Pattern IMAGE = Pattern.compile("^!\\[([\\d.]*)\\]\\(([^)]+)\\)$");
  private static final Pattern ITEM = Pattern.compile("^(-|\\d+\\.) (" + IN_LINE + "+)$");
  private static final double MM_PER_INCH = 25.4;
  private static final double PIXELS_PER_INCH = 96;
  private static final int MOST_BAND_PARTS = 3;
  private static final int LEAST_WEIGHT = 8;
  private static final int MOST_WEIGHT = 40;
  private static final int CELL_ROOM = 2;
  private static final List<Integer> MARGIN_FORMS = List.of(1, 2, 4);

  private Documents() {}

  /** What a text of a document is built with. `band` is set in a header or footer: only there {page} and {pages} exist. */
  private record Context(Map<String, Object> theme, Function<String, byte[]> images, String band) {}

  /**
   * The model of a document.
   *
   * @param definition the parsed definition, a map
   * @param data the item that the document shows, or null to take the definition's own `data`
   * @param theme the parsed theme file, or null to take the definition's own `theme`
   * @param images the bytes of an image by the path that a text names
   * @throws IllegalArgumentException with the place in the definition, when it does not fit its data or computes a value
   */
  public static Map<String, Object> model(Object definition, Map<String, Object> data, Object theme, Function<String, byte[]> images) {
    Opened opened = opened(definition, theme, null);
    Map<String, Object> own = opened.own();
    Map<String, Object> base = opened.base();
    Map<String, Object> look = opened.look();
    Values.refuseTooDeep(data, "data");
    Scope root = new Scope(data != null ? data : own.get("data") instanceof Map<?, ?> inline ? Values.object(inline) : Map.of(), null);
    Context context = new Context(look, images, null);
    String title = at("title", () -> filled(own.get("title") == null ? "" : Values.text(own.get("title")), root, context));
    Scope banding = new Scope(Map.of("title", title), root);
    Map<String, Object> model = new LinkedHashMap<>();
    model.put("title", title);
    model.put("theme", look);
    model.put("page", at("page", () -> page(base, own)));
    model.put("header", bandOf("header", "", own, base, banding, context));
    model.put("footer", bandOf("footer", DEFAULT_FOOTER, own, base, banding, context));
    model.put("blocks", blocks(own.get("body"), root, context, "body"));
    return model;
  }

  /**
   * Refuses a definition that will not print, when it is stored and no data is there. It must compute nothing, and
   * each of its paths must lie in the shape of its data. Where the shape says of every part what it holds, the
   * definition is then built three times from data made of the shape: with every value, the same with every
   * {@code if} left out, and with only the values that the data must hold.
   *
   * @param shape a value by its kind (text, number, boolean, day, each with ? where the data may hold none), an
   *     object by its members, a list by the shape of one row in a list of one entry, or any
   * @param theme the parsed theme file, or null to take the definition's own `theme`
   * @throws IllegalArgumentException with the place in the definition, or in the shape
   */
  public static void check(Object definition, Object shape, Object theme, Function<String, byte[]> images) {
    DefinitionCheck.check(definition, shape, theme, images);
  }

  /** Judges a definition without data, as far as that goes: its keys, its theme, its page, the core and its paths in the shape. */
  static void judge(Object definition, Object theme, Shape shape) {
    Opened opened = opened(definition, theme, shape);
    at("page", () -> page(opened.base(), opened.own()));
  }

  /** A definition as far as it is read without data: its own entries, those of its theme, and the look. */
  private record Opened(Map<String, Object> own, Map<String, Object> base, Map<String, Object> look) {}

  private static Opened opened(Object written, Object themeFile, Shape shape) {
    Values.refuseTooDeep(written, "definition");
    Values.refuseTooDeep(themeFile, "theme");
    Object definition = Values.ordered(written);
    Object theme = Values.ordered(themeFile);
    if (!(definition instanceof Map<?, ?> given)) throw new IllegalArgumentException("a document needs title and body");
    Map<String, Object> own = Values.object(given);
    only(own, concat(List.of("title", "theme", "data", "body"), LAYOUT), "document");
    Object themeGiven = theme != null ? theme : own.get("theme") != null ? own.get("theme") : Map.of();
    if (!(themeGiven instanceof Map<?, ?> themeMap)) throw new IllegalArgumentException("theme: expected a file or {key: value}");
    Map<String, Object> base = Values.object(themeMap);
    Map<String, Object> look = defaultTheme();
    only(base, concat(concat(List.copyOf(look.keySet()), SIGNS), LAYOUT), "theme");
    for (String key : TEXTS) {
      if (base.containsKey(key) && !(base.get(key) instanceof String)) throw new IllegalArgumentException("theme: " + key + " must be a text");
    }
    if (base.containsKey("size") && !(base.get("size") instanceof Number size && size.doubleValue() >= SMALLEST_SIZE && size.doubleValue() <= LARGEST_SIZE)) {
      throw new IllegalArgumentException("theme: size must be a number from " + Values.text(SMALLEST_SIZE) + " to " + Values.text(LARGEST_SIZE));
    }
    LocaleForms.of(base.containsKey("locale") ? base.get("locale") : look.get("locale"));
    base.forEach((key, value) -> { if (!LAYOUT.contains(key)) look.put(key, value); });
    Definitions.read(own, base, shape);
    return new Opened(own, base, look);
  }

  /**
   * Refuses a definition that computes a value, or that reads a path which the shape of its data does not hold.
   * It needs no data, so a definition can be judged when it is stored or when an application starts.
   *
   * @param shape what the data of the document holds, or null to judge the computation alone
   * @throws IllegalArgumentException with the place in the definition
   */
  static void check(Object written, Shape shape) {
    Values.refuseTooDeep(written, "definition");
    Object definition = Values.ordered(written);
    if (!(definition instanceof Map<?, ?> given)) throw new IllegalArgumentException("a document needs title and body");
    Map<String, Object> own = Values.object(given);
    only(own, concat(List.of("title", "theme", "data", "body"), LAYOUT), "document");
    Definitions.read(own, own.get("theme") instanceof Map<?, ?> theme ? Values.object(theme) : Map.of(), shape);
  }

  private static Map<String, Object> defaultTheme() {
    Map<String, Object> theme = new LinkedHashMap<>();
    theme.put("font", "Arial");
    theme.put("size", 10.0);
    theme.put("color", "1F3A5F");
    theme.put("locale", "en");
    theme.put("currency", "EUR");
    theme.put("total", "Total");
    return theme;
  }

  private static <T> List<T> concat(List<T> first, List<T> second) {
    List<T> all = new ArrayList<>(first);
    all.addAll(second);
    return all;
  }

  private static void only(Map<String, Object> map, List<String> allowed, String where) {
    for (String key : map.keySet()) {
      if (!allowed.contains(key)) throw new IllegalArgumentException(where + ": \"" + key + "\" is unknown, allowed: " + String.join(", ", allowed));
    }
  }

  /** Names the place of a mistake, unless a place deeper in the definition has named it already. */
  static <T> T at(String where, Supplier<T> build) {
    try {
      return build.get();
    } catch (IllegalArgumentException e) {
      String message = e.getMessage() == null ? "" : e.getMessage();
      throw new IllegalArgumentException(PLACED.matcher(message).find() ? message : where + ": " + message);
    }
  }

  private static Map<String, Object> page(Map<String, Object> theme, Map<String, Object> own) {
    Map<String, Object> page = new LinkedHashMap<>(Map.of("size", "A4", "landscape", false, "margin", 20.0));
    for (Map<String, Object> source : List.of(theme, own)) {
      if (source.get("page") != null && !(source.get("page") instanceof Map)) throw new IllegalArgumentException("expected {size, landscape, margin}");
      if (source.get("page") instanceof Map<?, ?> given) page.putAll(Values.object(given));
    }
    only(page, List.of("size", "landscape", "margin"), "page");
    if (!"A4".equals(page.get("size")) && !"LETTER".equals(page.get("size"))) {
      throw new IllegalArgumentException("size \"" + Values.text(page.get("size")) + "\" is unknown, allowed: A4, LETTER");
    }
    List<?> sides = page.get("margin") instanceof List<?> list ? list : java.util.Collections.singletonList(page.get("margin"));
    if (!MARGIN_FORMS.contains(sides.size()) || sides.stream().anyMatch(side -> !(side instanceof Number number) || number.doubleValue() < 0)) {
      throw new IllegalArgumentException("margin: one number, [top/bottom, left/right] or [top, right, bottom, left] in mm");
    }
    double top = ((Number) sides.get(0)).doubleValue();
    double right = sides.size() > 1 ? ((Number) sides.get(1)).doubleValue() : top;
    double bottom = sides.size() > 2 ? ((Number) sides.get(2)).doubleValue() : top;
    double left = sides.size() > 2 ? ((Number) sides.get(3)).doubleValue() : right;
    double[] paper = PAPER.get((String) page.get("size"));
    boolean landscape = Boolean.TRUE.equals(page.get("landscape"));
    if (left + right >= paper[landscape ? 1 : 0] || top + bottom >= paper[landscape ? 0 : 1]) throw new IllegalArgumentException("margin: the margins leave no room on the page");
    Map<String, Object> margin = new LinkedHashMap<>();
    margin.put("top", top);
    margin.put("right", right);
    margin.put("bottom", bottom);
    margin.put("left", left);
    Map<String, Object> model = new LinkedHashMap<>();
    model.put("size", page.get("size"));
    model.put("landscape", Boolean.TRUE.equals(page.get("landscape")));
    model.put("margin", margin);
    return model;
  }

  /** The document's header or footer replaces the theme's. */
  private static Map<String, Object> bandOf(String key, String standard, Map<String, Object> own, Map<String, Object> theme, Scope scope, Context context) {
    Object given = (own.containsKey(key) ? own : theme).get(key);
    Context inBand = new Context(context.theme(), context.images(), key);
    return at(key, () -> band(given == null ? standard : given, scope, inBand));
  }

  /** "left | center | right", a list of blocks, or {first, rest} for a first page of its own. */
  private static Map<String, Object> band(Object given, Scope scope, Context context) {
    Map<String, Object> band = new LinkedHashMap<>();
    if (given instanceof Map<?, ?> map && (map.containsKey("first") || map.containsKey("rest"))) {
      Map<String, Object> pages = Values.object(map);
      only(pages, List.of("first", "rest"), "header/footer");
      band.put("first", strip(pages.get("first") == null ? "" : pages.get("first"), scope, context));
      band.put("rest", strip(pages.get("rest") == null ? "" : pages.get("rest"), scope, context));
      return band;
    }
    List<Object> both = strip(given, scope, context);
    band.put("first", both);
    band.put("rest", both);
    return band;
  }

  private static List<Object> strip(Object given, Scope scope, Context context) {
    if ("".equals(given)) return List.of();
    List<String> parts = parts(given);
    if (parts.size() > MOST_BAND_PARTS) throw new IllegalArgumentException("at most three parts: left | center | right");
    if (parts.size() > 1) {
      List<String> aligns = parts.size() == 2 ? List.of("left", "right") : ALIGNS;
      List<Object> cells = new ArrayList<>();
      for (int i = 0; i < parts.size(); i++) cells.add(rowCell(1.0 / parts.size(), aligned(text(parts.get(i), scope, context), aligns.get(i))));
      return List.of(block("row", "cells", cells));
    }
    return unbroken(blocks(given, scope, context, context.band()), "header/footer");
  }

  /**
   * The parts of "left | center | right". The bar inside {value | format} is no separator. A brace that never closes
   * ends a piece, and the last piece of a part stands for it, as the reference's pattern reads the line.
   */
  static List<String> parts(Object given) {
    List<String> parts = new ArrayList<>();
    if (!(given instanceof String line) || Values.trimmed(line).contains("\n")) return parts;
    parts.add("");
    StringBuilder piece = new StringBuilder();
    Runnable close = () -> {
      if (piece.length() > 0) parts.set(parts.size() - 1, Values.trimmed(piece.toString()));
      piece.setLength(0);
    };
    int closed = closedLength(line);
    for (int at = 0; at < line.length(); at++) {
      char sign = line.charAt(at);
      int end = sign == '{' && at < closed ? line.indexOf('}', at) : -1;
      if (sign == '|') {
        close.run();
        parts.add("");
      } else if (sign != '{') {
        piece.append(sign);
      } else if (end < 0) {
        close.run();
      } else {
        piece.append(line, at, end + 1);
        at = end;
      }
    }
    close.run();
    return parts;
  }

  private static Map<String, Object> block(String kind, Object... members) {
    Map<String, Object> block = new LinkedHashMap<>();
    block.put("kind", kind);
    for (int i = 0; i < members.length; i += 2) block.put((String) members[i], members[i + 1]);
    return block;
  }

  private static Map<String, Object> rowCell(double share, List<Object> blocks) {
    Map<String, Object> cell = new LinkedHashMap<>();
    cell.put("share", share);
    cell.put("blocks", blocks);
    return cell;
  }

  private static List<Object> unbroken(List<Object> blocks, String where) {
    for (Object block : blocks) {
      if ("pagebreak".equals(((Map<?, ?>) block).get("kind"))) throw new IllegalArgumentException("the page break --- is not allowed in: " + where);
    }
    return blocks;
  }

  @SuppressWarnings("unchecked") // a block of the model is a map that this class has built
  private static List<Object> aligned(List<Object> blocks, String align) {
    List<Object> out = new ArrayList<>();
    for (Object each : blocks) {
      Map<String, Object> block = new LinkedHashMap<>((Map<String, Object>) each);
      String kind = (String) block.get("kind");
      if (kind.equals("row")) {
        List<Object> cells = new ArrayList<>();
        for (Object cell : (List<Object>) block.get("cells")) {
          Map<String, Object> inner = (Map<String, Object>) cell;
          cells.add(rowCell((double) inner.get("share"), aligned((List<Object>) inner.get("blocks"), align)));
        }
        block.put("cells", cells);
      } else if (List.of("heading", "paragraph", "image").contains(kind)) {
        block.putIfAbsent("align", align);
      } else if (!kind.equals("pagebreak")) {
        throw new IllegalArgumentException("align applies to text and images only");
      }
      out.add(block);
    }
    return out;
  }

  private static List<Object> blocks(Object body, Scope scope, Context context, String where) {
    List<?> items = body instanceof List<?> list ? list : java.util.Collections.singletonList(body);
    List<Object> out = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      Object item = items.get(i);
      String place = where + "[" + (i + 1) + "]";
      out.addAll(at(place, () -> block(item, scope, context, place)));
    }
    return out;
  }

  private static List<Object> block(Object given, Scope scope, Context context, String where) {
    if (given instanceof String text) return text(text, scope, context);
    if (!(given instanceof Map<?, ?> map)) throw new IllegalArgumentException("expected text or a block");
    Map<String, Object> item = Values.object(map);
    List<String> kinds = KINDS.stream().filter(item::containsKey).toList();
    if (kinds.size() != 1) {
      throw new IllegalArgumentException("exactly one of " + String.join(", ", KINDS) + " is needed, found: " + String.join(", ", item.keySet()));
    }
    String kind = kinds.get(0);
    List<String> allowed = new ArrayList<>(List.of("if", "each", "align", kind));
    if (kind.equals("table")) allowed.addAll(List.of("columns", "sum", "totals"));
    if (kind.equals("row")) allowed.add("widths");
    only(item, allowed, "block");
    if (item.containsKey("each")) {
      String each = Values.text(item.remove("each"));
      List<Object> out = new ArrayList<>();
      for (Map<String, Object> row : Expression.rows(Expression.evaluate(Expression.read(each).expression(), scope), each)) {
        out.addAll(block(item, new Scope(row, scope), context, where));
      }
      return out;
    }
    if (item.containsKey("if") && !Values.holds(Expression.evaluate(Expression.read(Values.text(item.get("if"))).expression(), scope))) return List.of();
    if (item.containsKey("align")) {
      Object align = item.remove("align");
      item.remove("if");
      if (!(align instanceof String) || !ALIGNS.contains(align)) throw new IllegalArgumentException("align: left, center or right");
      return aligned(block(item, scope, context, where), (String) align);
    }
    return switch (kind) {
      case "row" -> List.of(row(item, scope, context, where));
      case "text" -> text(Values.text(item.get("text")), scope, context);
      case "body" -> blocks(item.get("body"), scope, context, where + ".body");
      case "fields" -> List.of(fields(item.get("fields"), scope, context));
      default -> table(item, scope, context);
    };
  }

  /** Each entry is one cell: a block, or a list of blocks that stand below each other. */
  private static Map<String, Object> row(Map<String, Object> item, Scope scope, Context context, String where) {
    if (!(item.get("row") instanceof List<?> cells) || cells.isEmpty()) throw new IllegalArgumentException("row: expected a list");
    Object given = item.get("widths");
    List<?> widths = given == null ? java.util.Collections.nCopies(cells.size(), 1.0) : given instanceof List<?> list ? list : List.of();
    if (widths.size() != cells.size() || widths.stream().anyMatch(width -> !(width instanceof Number number) || number.doubleValue() <= 0)) {
      throw new IllegalArgumentException("widths: " + cells.size() + " numbers above 0 are needed");
    }
    double all = 0; // added one by one, as the reference adds: a stream's sum corrects its rounding and differs in the last digit
    for (Object width : widths) all += ((Number) width).doubleValue();
    List<Object> out = new ArrayList<>();
    for (int i = 0; i < cells.size(); i++) {
      out.add(rowCell(((Number) widths.get(i)).doubleValue() / all, unbroken(blocks(cells.get(i), scope, context, where + ".row[" + (i + 1) + "]"), "row")));
    }
    return block("row", "cells", out);
  }

  /** A label with the expression of its value. */
  record Named(String label, String source) {}

  /** {Label: expression}, or the short form [path, path], whose labels come from the paths. */
  static List<Named> named(Object given) {
    List<Named> out = new ArrayList<>();
    if (given instanceof Map<?, ?> map) {
      // The reference's language moves a key that is a whole number before the others, so it refuses such a label in a map.
      for (Object label : map.keySet()) {
        if (WHOLE_NUMBER.matcher(String.valueOf(label)).matches()) {
          throw new IllegalArgumentException("the label \"" + label + "\" is a whole number, which a map does not keep in its place; write a list of {Label: expression}");
        }
      }
      map.forEach((label, source) -> out.add(new Named(String.valueOf(label), Values.text(source))));
    } else if (given instanceof List<?> list) {
      for (Object entry : list) {
        if (entry instanceof Map<?, ?> one && one.size() == 1) {
          Map.Entry<?, ?> labelled = one.entrySet().iterator().next();
          out.add(new Named(String.valueOf(labelled.getKey()), Values.text(labelled.getValue())));
          continue;
        }
        String source = Values.text(entry);
        String[] path = Values.trimmed(source.split("\\|", -1)[0]).split("\\.", -1);
        String name = path[path.length - 1];
        out.add(new Named(name.isEmpty() ? name : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1), source));
      }
    } else {
      throw new IllegalArgumentException("expected {Label: expression} or [path, …]");
    }
    return out;
  }

  private static Cell cell(String source, Scope scope, Context context) {
    if (source.contains("{")) return new Cell(filled(source, scope, context), "text");
    Formatted formatted = Expression.read(source);
    return Values.cell(Expression.evaluate(formatted.expression(), scope), formatted.format());
  }

  private static Map<String, Object> fields(Object given, Scope scope, Context context) {
    List<Object> rows = new ArrayList<>();
    for (Named field : named(given)) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("label", field.label());
      row.put("cell", cell(field.source(), scope, context).json());
      rows.add(row);
    }
    return block("fields", "rows", rows);
  }

  /** The cells of one row. The columns that show a path are read first, as the reference reads them, so both meet the mistakes of a row in one order. */
  private static List<Cell> cellsOfRow(List<Named> columns, Scope row, Context context) {
    Cell[] cells = new Cell[columns.size()];
    for (int i = 0; i < cells.length; i++) if (showsAPath(columns.get(i))) cells[i] = cell(columns.get(i).source(), row, context);
    for (int i = 0; i < cells.length; i++) if (cells[i] == null) cells[i] = cell(columns.get(i).source(), row, context);
    return new ArrayList<>(List.of(cells));
  }

  private static boolean showsAPath(Named column) {
    return !column.source().contains("{") && Expression.read(column.source()).expression() instanceof Expression.Path;
  }

  /** The table as one block, or none: an empty list without columns names no column, and a table of none is no table. */
  private static List<Object> table(Map<String, Object> item, Scope scope, Context context) {
    String list = Values.text(item.get("table"));
    List<Map<String, Object>> data = Expression.rows(Expression.evaluate(Expression.read(list).expression(), scope), list);
    List<String> keys = data.isEmpty() ? List.of() : List.copyOf(data.get(0).keySet());
    if (item.get("columns") == null && keys.stream().anyMatch(key -> WHOLE_NUMBER.matcher(key).matches())) {
      throw new IllegalArgumentException("table: a key of the rows is a whole number, which does not keep its place; name the columns");
    }
    List<Named> columns = named(item.get("columns") != null ? item.get("columns") : keys);
    for (Named column : columns) if (!column.source().contains("{")) Expression.read(column.source());
    List<List<Cell>> rows = new ArrayList<>();
    for (Map<String, Object> values : data) {
      Scope row = new Scope(values, scope);
      rows.add(cellsOfRow(columns, row, context));
    }
    // One column has one number format: a single decimal makes the whole column decimal.
    for (int i = 0; i < columns.size(); i++) {
      int column = i;
      if (rows.stream().anyMatch(row -> row.get(column).format().equals("number"))) {
        rows.forEach(row -> { if (row.get(column).format().equals("int")) row.set(column, new Cell(row.get(column).value(), "number")); });
      }
    }
    if (item.containsKey("totals") && !(item.get("totals") instanceof Map)) throw new IllegalArgumentException("totals: expected {Column: expression}");
    List<Cell> totals = totals(item.get("totals"), columns, scope, context);
    List<Object> heads = new ArrayList<>();
    for (int i = 0; i < columns.size(); i++) {
      int column = i;
      List<Cell> cells = new ArrayList<>(rows.stream().map(row -> row.get(column)).toList());
      if (totals != null && totals.get(i) != null) cells.add(totals.get(i));
      List<Cell> filledCells = cells.stream().filter(cell -> cell.value() != null).toList();
      int weight = Math.max(LEAST_WEIGHT, columns.get(i).label().length() + CELL_ROOM);
      for (Cell cell : cells) weight = Math.max(weight, Values.shown(cell, context.theme()).length() + CELL_ROOM);
      Map<String, Object> head = new LinkedHashMap<>();
      head.put("label", columns.get(i).label());
      head.put("numeric", !filledCells.isEmpty() && filledCells.stream().allMatch(Cell::numeric));
      head.put("weight", (double) Math.min(MOST_WEIGHT, weight));
      heads.add(head);
    }
    Map<String, Object> table = block("table", "columns", heads, "rows", rows.stream().map(row -> row.stream().map(Cell::json).toList()).toList());
    if (totals != null) table.put("totals", totals.stream().map(total -> total == null ? null : total.json()).toList());
    table.put("totalLabel", context.theme().get("total"));
    return columns.isEmpty() ? List.of() : List.of(table);
  }

  /** The totals that the data holds, by the label of their column, read beside the table and not in a row. */
  private static List<Cell> totals(Object given, List<Named> columns, Scope scope, Context context) {
    if (given == null) return null;
    if (!(given instanceof Map<?, ?> map)) throw new IllegalArgumentException("totals: expected {Column: expression}");
    Map<String, Object> byLabel = Values.object(map);
    for (String label : byLabel.keySet()) {
      if (columns.stream().noneMatch(column -> column.label().equals(label))) throw new IllegalArgumentException("totals: there is no column \"" + label + "\"");
    }
    if (byLabel.isEmpty()) return null;
    List<Cell> totals = new ArrayList<>();
    for (Named column : columns) totals.add(byLabel.containsKey(column.label()) ? cell(Values.text(byLabel.get(column.label())), scope, context) : null);
    return totals;
  }

  private static String fill(String source, Scope scope, Context context) {
    Formatted formatted = Expression.read(source);
    return Values.shown(Values.cell(Expression.evaluate(formatted.expression(), scope), formatted.format()), context.theme());
  }

  private static String filled(String template, Scope scope, Context context) {
    int closed = closedLength(template);
    return FILLED.matcher(template.substring(0, closed)).replaceAll(match -> Matcher.quoteReplacement(fill(match.group(1), scope, context)))
        + template.substring(closed);
  }

  /** The runs of one line. Neighbours of one look are one run, so the model does not show where a value was filled in. */
  @SuppressWarnings("unchecked") // a run of the model is a map that push has built
  private static List<Object> runs(String line, Scope scope, Context context) {
    List<Object> runs = new ArrayList<>();
    boolean[] look = new boolean[2]; // bold, italic
    int closed = closedLength(line);
    runs(runs, look, INLINE, line.substring(0, closed), scope, context);
    runs(runs, look, LOOK, line.substring(closed), scope, context);
    for (Object run : runs) ((Map<String, Object>) run).compute("text", (name, text) -> text.toString());
    return runs;
  }

  /** Where the last closing bracket of a text ends. No placeholder starts past it, and a search there would read the rest once for each opening bracket. */
  static int closedLength(String text) {
    return text.lastIndexOf('}') + 1;
  }

  /** The placeholders of a text, found in its closed part alone. */
  static Matcher placeholders(String text) {
    return FILLED.matcher(text.substring(0, closedLength(text)));
  }

  private static void runs(List<Object> runs, boolean[] look, Pattern marks, String line, Scope scope, Context context) {
    Matcher matcher = marks.matcher(line);
    int from = 0;
    while (true) {
      boolean found = matcher.find();
      String plain = line.substring(from, found ? matcher.start() : line.length());
      if (!plain.isEmpty()) push(runs, plain, null, look);
      if (!found) return;
      String mark = matcher.group();
      from = matcher.end();
      if (mark.equals("**")) look[0] = !look[0];
      else if (mark.equals("*")) look[1] = !look[1];
      else if (context.band() != null && (mark.equals("{page}") || mark.equals("{pages}"))) push(runs, "", mark.equals("{page}") ? "current" : "total", look);
      else push(runs, fill(mark.substring(1, mark.length() - 1), scope, context), null, look);
    }
  }

  /** Adds to the runs of a line. A run gathers its text in a builder until the line is read, so a long line is copied once. */
  @SuppressWarnings("unchecked") // a run of the model is a map that this method has built
  private static void push(List<Object> runs, String text, String page, boolean[] look) {
    Map<String, Object> run = new LinkedHashMap<>();
    run.put("text", new StringBuilder(text));
    if (page != null) run.put("page", page);
    if (look[0]) run.put("bold", true);
    if (look[1]) run.put("italic", true);
    Map<String, Object> last = runs.isEmpty() ? null : (Map<String, Object>) runs.get(runs.size() - 1);
    boolean sameLook = last != null && page == null && !last.containsKey("page")
        && last.containsKey("bold") == look[0] && last.containsKey("italic") == look[1];
    if (sameLook) ((StringBuilder) last.get("text")).append(text);
    else runs.add(run);
  }

  /** A small Markdown. Structure is read before the data is filled in, so data never becomes markup. */
  private static List<Object> text(String source, Scope scope, Context context) {
    List<Object> out = new ArrayList<>();
    List<String> paragraph = new ArrayList<>();
    Runnable flush = () -> {
      if (!paragraph.isEmpty()) out.add(block("paragraph", "runs", runs(String.join("\n", paragraph), scope, context)));
      paragraph.clear();
    };
    for (String raw : source.split("\n", -1)) {
      String line = Values.trimmedEnd(raw);
      Matcher heading = HEADING.matcher(line);
      Matcher image = IMAGE.matcher(line);
      Matcher item = ITEM.matcher(line);
      if (heading.matches()) {
        flush.run();
        out.add(block("heading", "level", (double) heading.group(1).length(), "runs", runs(heading.group(2), scope, context)));
      } else if (image.matches()) {
        flush.run();
        String path = image.group(2);
        byte[] bytes = context.images() == null ? null : context.images().apply(path);
        if (bytes == null) throw new IllegalArgumentException("the image " + path + " is not given");
        Map<String, Object> loaded = Images.read(bytes, path);
        double mm = image.group(1).isEmpty() ? (double) loaded.get("width") * MM_PER_INCH / PIXELS_PER_INCH : width(image.group(1));
        if (!(mm > 0)) throw new IllegalArgumentException("the width of the image " + path + " must be a number of mm above 0");
        out.add(block("image", "image", loaded, "mm", mm));
      } else if (line.equals("---")) {
        flush.run();
        out.add(block("pagebreak"));
      } else if (item.matches()) {
        flush.run();
        addItem(out, !item.group(1).equals("-"), runs(item.group(2), scope, context));
      } else if (line.isEmpty()) {
        flush.run();
      } else {
        paragraph.add(line);
      }
    }
    flush.run();
    return out;
  }

  /** The number that digits and points write, or no number. */
  private static double width(String written) {
    try {
      return Double.parseDouble(written);
    } catch (NumberFormatException e) {
      return Double.NaN;
    }
  }

  @SuppressWarnings("unchecked") // a list of the model is a map that this method has built
  private static void addItem(List<Object> out, boolean ordered, List<Object> item) {
    Map<String, Object> last = out.isEmpty() ? null : (Map<String, Object>) out.get(out.size() - 1);
    if (last != null && "list".equals(last.get("kind")) && last.get("ordered").equals(ordered)) {
      ((List<Object>) last.get("items")).add(item);
    } else {
      out.add(block("list", "ordered", ordered, "items", new ArrayList<>(List.of(item))));
    }
  }
}
