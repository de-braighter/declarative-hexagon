package cloud.debraighter.hexagon;

import java.time.LocalDate;
import java.util.List;

/** A store that finds the items for which an action is due. */
public interface DueItems {
  /**
   * The ids of the items in one of the states whose date has come, in the order of the codes of their letters.
   *
   * @param date the property with the date. An item without it is never due
   * @param latest the latest date with which an item is due
   * @param behind only the items behind this id, or an empty text for the first ones
   */
  List<String> due(List<String> states, String date, LocalDate latest, String behind, int limit);
}
