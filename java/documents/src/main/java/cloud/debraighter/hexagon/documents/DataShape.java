package cloud.debraighter.hexagon.documents;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shape of a document's data as a host writes it, without the data: a value by its kind, with {@code ?} where
 * the data may hold none, such as {@code number?}; an object by its members; a list by the shape of one row, in a
 * list of one entry; or {@code any}, of which nothing is known.
 */
final class DataShape implements Shape {
  private static final String OPEN = "any";
  private static final String OPTIONAL = "?";
  /** A value of each kind, of which data on trial is made. */
  private static final Map<String, Object> SAMPLES = samples();
  private static final String EXPECTED = ": expected text, number, boolean, day, each with ? where the data may hold none, an object of members, [row] or any";

  /** The kind of a value with its {@code ?}, or {@code any}; null for an object and a list. */
  private final String value;
  private final Map<String, DataShape> members;
  private final DataShape row;

  private DataShape(String value, Map<String, DataShape> members, DataShape row) {
    this.value = value;
    this.members = members;
    this.row = row;
  }

  private static Map<String, Object> samples() {
    Map<String, Object> samples = new LinkedHashMap<>();
    samples.put("text", "Text");
    samples.put("number", 1.0);
    samples.put("boolean", true);
    samples.put("day", "2026-01-31");
    return samples;
  }

  private static String kind(String value) {
    return value.endsWith(OPTIONAL) ? value.substring(0, value.length() - OPTIONAL.length()) : value;
  }

  /** Reads a shape where it enters, such as from a file, and names the place of what is none. */
  static DataShape read(Object written, String where) {
    Values.refuseTooDeep(written, where);
    return readOrdered(Values.ordered(written), where);
  }

  private static DataShape readOrdered(Object raw, String where) {
    if (raw instanceof String text && (text.equals(OPEN) || SAMPLES.containsKey(kind(text)))) return new DataShape(text, null, null);
    if (raw instanceof List<?> list) {
      if (list.size() != 1) throw new IllegalArgumentException(where + ": a list is written as [row], with the shape of one row");
      return new DataShape(null, null, readOrdered(list.get(0), where + "[]"));
    }
    if (!(raw instanceof Map<?, ?> map)) throw new IllegalArgumentException(where + EXPECTED);
    Map<String, DataShape> members = new LinkedHashMap<>();
    map.forEach((name, member) -> members.put(String.valueOf(name), readOrdered(member, where + "." + name)));
    return new DataShape(null, members, null);
  }

  boolean isObject() {
    return members != null;
  }

  private boolean isOpen() {
    return OPEN.equals(value);
  }

  @Override
  public Shape member(String name) {
    if (isOpen()) return this;
    return members == null ? null : members.get(name);
  }

  /** A row that is no object stands under the name "value", as the build reads it. */
  @Override
  public Shape rows() {
    if (isOpen()) return this;
    if (row == null) return null;
    return row.isObject() || row.isOpen() ? row : new DataShape(null, Map.of("value", row), null);
  }

  @Override
  public boolean optional() {
    return value != null && value.endsWith(OPTIONAL);
  }

  /** Whether the shape says of every part what it holds, so that data made of it stands for the real data. */
  boolean isCertain() {
    if (row != null) return row.isCertain();
    return members == null ? !isOpen() : members.values().stream().allMatch(DataShape::isCertain);
  }

  /** Data of an object's shape. With {@code all} every value and one row per list; otherwise only what the data must hold. */
  Map<String, Object> sample(boolean all) {
    Map<String, Object> sample = new LinkedHashMap<>();
    members.forEach((name, member) -> sample.put(name, member.sampleOfAny(all)));
    return sample;
  }

  private Object sampleOfAny(boolean all) {
    if (row != null) return all ? List.of(row.sampleOfAny(true)) : List.of();
    if (members != null) return sample(all);
    return isOpen() || (!all && optional()) ? null : SAMPLES.get(kind(value));
  }
}
