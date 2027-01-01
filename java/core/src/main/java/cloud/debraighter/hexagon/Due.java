package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * When an action is due without anybody calling it. The schema of the weave file lets it name one date alone.
 *
 * @param on the property with the date on which it is due, or null
 * @param after the property with the date after which it is due, or null
 * @param before the property with the date before which it is due, or null
 * @param days how many days after or before, or null on the date itself
 */
public record Due(String on, String after, String before, Integer days) {
  /** The property with the date. */
  public String date() {
    return on != null ? on : after != null ? after : before;
  }

  /** The latest date with which an item is due on this day. */
  public LocalDate latest(LocalDate today) {
    if (on != null) return today;
    return after != null ? today.minusDays(days) : today.plusDays(days);
  }

  /** As the model writes it, such as {@code 30 days after issued}. */
  public String description() {
    return (on != null ? "on " : days + " days " + (after != null ? "after " : "before ")) + date();
  }

  /**
   * Refuses an action that is due by itself where no item could tell when, or where it would be due again and again.
   *
   * @param stored the contract without the totals
   * @param input what the contract lets the caller give, or null
   * @param all every action of the resource
   */
  static void check(Resource.Transition transition, Contract.Entry stored, String driven, Resource.Input input,
      Collection<Resource.Transition> all) {
    require(driven.equals(Registry.SQL), "it needs the driven adapter '" + Registry.SQL + "'");
    String date = transition.due().date();
    ObjectNode schema = stored.properties().get(date);
    require(schema != null && Resource.type(schema).equals("string") && schema.path("format").asText().equals("date"),
        "'" + date + "' is no date of the item");
    require(input == null || !input.required(), "the action needs an input, which nobody gives");
    Set<String> reached = reached(transition.to(), all);
    transition.from().stream().filter(reached::contains).findFirst().ifPresent(again -> require(false,
        "the item would come back to '" + again + "' by itself, and the action would be due again and again"));
  }

  /** The states that an item gets to from this one without anybody calling an action, with the state itself. */
  private static Set<String> reached(String first, Collection<Resource.Transition> all) {
    Set<String> reached = new LinkedHashSet<>();
    List<String> next = new ArrayList<>(List.of(first));
    while (!next.isEmpty()) {
      String state = next.removeFirst();
      if (!reached.add(state)) continue;
      all.stream().filter(one -> one.due() != null && one.from().contains(state)).forEach(one -> next.add(one.to()));
    }
    return reached;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
