package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A property whose value the application gives once: the next number of a row without gaps.
 *
 * @param start the first number of a row, unless the items already show a higher one
 * @param form the text around the number, such as {@code R-{year}-{number:4}}, or null if the property holds the number itself
 * @param date the property whose year the form shows, or null. Each year has a row of its own
 * @param in the states in which an item has to have its number. Without any it gets one at once
 */
public record ConsecutiveNumber(Long start, String form, String date, List<String> in) {
  /** The place of the number in a form, with the least count of its digits. */
  private static final Pattern NUMBER = Pattern.compile("\\{number(?::([1-9]))?}");
  private static final String YEAR = "{year}";
  /** A number with more digits is none of ours, so that both builds count without losing any. */
  private static final Pattern DIGITS = Pattern.compile("[0-9]{1,15}");
  private static final Pattern DATE = Pattern.compile("([0-9]{4})-[0-9]{2}-[0-9]{2}");

  public ConsecutiveNumber {
    start = start == null ? 1 : start;
    in = in == null ? List.of() : List.copyOf(in);
  }

  /**
   * Refuses a number that does not fit the contract.
   *
   * @param entry the contract with the totals
   * @param stored the contract without them
   */
  void check(String property, Contract.Entry entry, Contract.Entry stored, String driven, Declarations.Special special,
      Map<String, RuleBinding> rules) {
    ObjectNode schema = entry.properties().get(property);
    require(schema != null, "the contract has no such property");
    require(!property.equals("id"), "'id' names the item itself");
    require(schema.path("readOnly").asBoolean(), "the property has to be read-only, since the application gives the number");
    String type = Resource.type(schema);
    require(form != null || type.equals("integer"), "without a form the property has to be an integer");
    require(form == null || type.equals("string"), "with a form the property has to be a text");
    require(driven.equals(Registry.SQL), "it needs the driven adapter '" + Registry.SQL + "'");
    checkYear(stored);
    if (!in.isEmpty()) checkStates(property, entry, special.state());
    checkWriters(property, special, rules);
  }

  private void checkYear(Contract.Entry stored) {
    boolean showsYear = form != null && form.contains(YEAR);
    require(date != null || !showsYear, "'" + YEAR + "' needs 'date', the property whose year counts");
    if (date == null) return;
    require(showsYear, "'date' has no effect without '" + YEAR + "' in the form");
    ObjectNode schema = stored.properties().get(date);
    require(schema != null && Resource.type(schema).equals("string") && schema.path("format").asText().equals("date"),
        "'" + date + "' is no date of the item");
  }

  private void checkStates(String property, Contract.Entry entry, String state) {
    ObjectNode schema = state == null ? null : entry.properties().get(state);
    require(schema != null, "'in' needs 'state', the name of a property with an enum");
    List<String> known = new ArrayList<>();
    schema.path("enum").forEach(one -> known.add(one.asText()));
    for (String named : in) {
      require(known.contains(named), "'in' names the state '" + named + "', the contract knows " + known);
    }
    String first = schema.path("default").asText();
    boolean required = entry.schema().path("required").valueStream().anyMatch(one -> one.asText().equals(property));
    require(!required || in.contains(first), "the contract requires it, but an item in state '" + first + "' has none yet");
  }

  /** Who else would write the number. */
  private static void checkWriters(String property, Declarations.Special special, Map<String, RuleBinding> rules) {
    require(!special.totals().containsKey(property), "it is a total too");
    special.actions().forEach((action, transition) -> require(!transition.set().containsKey(property),
        "the action '" + action + "' sets it, but only the application gives the number"));
    rules.values().forEach(rule -> require(!rule.outputs().containsKey(property),
        "the rule '" + rule.name() + "' gives it a value, but only the application gives the number"));
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  /** As the model writes it, such as {@code R-{year}-{number:4} by issued in [sent] from 1}. */
  String description() {
    return (form == null ? "{number}" : form) + (date == null ? "" : " by " + date) + (in.isEmpty() ? "" : " in " + in) + " from " + start;
  }

  /** Whether an item has to have the number in the state that it is in. */
  public boolean isDue(Resource resource, ObjectNode item) {
    return in.isEmpty() || in.contains(item.path(resource.state()).asText());
  }

  /** The year that the number of the item shows, or null if its form shows none. */
  public String year(String property, ObjectNode item) {
    if (date == null) return null;
    Matcher known = DATE.matcher(item.path(date).asText());
    if (known.matches()) return known.group(1);
    throw Problem.missingDate(date, property);
  }

  /** Sets the number as the item shows it. */
  public void show(ObjectNode item, String property, long count) {
    if (form == null) item.put(property, count);
    else item.put(property, shown(count, year(property, item)));
  }

  private String shown(long count, String year) {
    String text = withYear(year);
    Matcher place = NUMBER.matcher(text);
    if (!place.find()) throw new IllegalStateException("The form has no place for the number");
    String digits = Long.toString(count);
    int width = place.group(1) == null ? 1 : Integer.parseInt(place.group(1));
    return text.substring(0, place.start()) + "0".repeat(Math.max(0, width - digits.length())) + digits + text.substring(place.end());
  }

  private String withYear(String year) {
    String text = form == null ? "{number}" : form;
    return year == null ? text : text.replace(YEAR, year);
  }

  /** The highest number that these values show, or 0 if none shows any. Values of another form do not count. */
  public long highest(List<String> values, String year) {
    String text = withYear(year);
    Matcher place = NUMBER.matcher(text);
    if (!place.find()) throw new IllegalStateException("The form has no place for the number");
    String before = text.substring(0, place.start());
    String after = text.substring(place.end());
    return values.stream()
        .filter(value -> value.length() > before.length() + after.length() && value.startsWith(before) && value.endsWith(after))
        .map(value -> value.substring(before.length(), value.length() - after.length()))
        .filter(digits -> DIGITS.matcher(digits).matches())
        .mapToLong(Long::parseLong).max().orElse(0);
  }
}
