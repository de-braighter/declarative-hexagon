package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Makes the entries of a history. A store writes them in the transaction of the change that they tell of. */
public final class HistoryEntry {
  /** What an entry calls a change that no action has made. */
  public static final String CREATE = "create";
  public static final String UPDATE = "update";
  public static final String DELETE = "delete";

  /** Always with three digits of a second, so that the times sort as texts. */
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

  /** When an entry is made: the time in milliseconds, and its position among the entries of the same one. */
  private record Moment(long time, int position) {}

  /** How many positions the 12 bits of an id hold. */
  private static final int MOST_IN_ONE_MILLISECOND = 4096;
  private static Moment last = new Moment(0, 0);

  private HistoryEntry() {}

  /**
   * The names of the properties that hold something else after a change, in the order of the contract. One without a
   * value is as good as absent.
   *
   * @param before the item as it was stored, or null for a new one
   */
  public static List<String> changed(Resource resource, ObjectNode before, ObjectNode after) {
    return resource.stored().properties().keySet().stream()
        .filter(property -> !property.equals("id") && !same(before == null ? null : before.get(property), after.get(property))).toList();
  }

  private static boolean same(JsonNode before, JsonNode after) {
    boolean wasEmpty = before == null || before.isNull();
    boolean isEmpty = after == null || after.isNull();
    return wasEmpty || isEmpty ? wasEmpty && isEmpty : before.equals(HistoryEntry::compare, after);
  }

  /** A number is the same however it is written, such as 1.5 and 1.50. */
  private static int compare(JsonNode one, JsonNode other) {
    if (one.isNumber() && other.isNumber()) return one.decimalValue().compareTo(other.decimalValue());
    return one.equals(other) ? 0 : 1;
  }

  /**
   * The entry of a history for one change.
   *
   * @param what one of the words above, or the name of the action, such as approve
   * @param item the item after the change, or as it was at last before a deletion
   * @param person who has made the change, or null
   */
  public static ObjectNode of(History history, String what, ObjectNode item, List<String> changed, Person person) {
    Moment now = now();
    ObjectNode entry = JsonNodeFactory.instance.objectNode().put("id", id(now));
    history.properties().forEach((word, property) -> {
      switch (word) {
        case ITEM -> entry.set(property, item.get("id"));
        case AT -> entry.put(property, TIME.format(Instant.ofEpochMilli(now.time())));
        case WHAT -> entry.put(property, what);
        case BY -> {
          if (person != null) entry.put(property, person.id());
        }
        case NAME -> {
          if (person != null) entry.put(property, person.name());
        }
        case CHANGED -> {
          ArrayNode names = entry.putArray(property);
          changed.forEach(names::add);
        }
      }
    });
    history.values().stream().filter(item::hasNonNull).forEach(property -> entry.set(property, item.get(property)));
    return entry;
  }

  /** Later than every moment before it in this process, even if the clock has gone back. */
  private static synchronized Moment now() {
    long time = System.currentTimeMillis();
    if (time > last.time()) last = new Moment(time, 0);
    else if (last.position() + 1 < MOST_IN_ONE_MILLISECOND) last = new Moment(last.time(), last.position() + 1);
    else last = new Moment(last.time() + 1, 0);
    return last;
  }

  /** A UUID of version 7. A list without an order of its own shows the entries by their ids, and so in the order of their time. */
  private static String id(Moment moment) {
    long high = moment.time() << 16 | 7L << 12 | moment.position();
    long low = ThreadLocalRandom.current().nextLong() >>> 2 | 1L << 63;
    return new UUID(high, low).toString();
  }
}
