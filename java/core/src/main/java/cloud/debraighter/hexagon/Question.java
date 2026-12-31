package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;

/**
 * What a rule wants to know of other items: a property of one, or how many fit and what a property of them adds up to.
 *
 * @param of the path of the resource whose items are asked
 * @param property the property to read or to add up, or null for a count
 * @param reference the property of the asking item that names the one asked, or null
 * @param except the id of the item of the call itself, which never counts, or null
 */
public record Question(String of, Measure measure, String property, String reference, List<Condition> conditions, String except) {
  public enum Measure { VALUE, SUM, COUNT }

  /** How a property of an item has to stand to the value of a condition. */
  public enum Comparison {
    IS("is", "="), BELOW("below", "<"), ABOVE("above", ">"), AT_MOST("atMost", "<="), AT_LEAST("atLeast", ">=");

    /** As the weave file writes it. */
    public final String word;
    public final String sql;

    Comparison(String word, String sql) {
      this.word = word;
      this.sql = sql;
    }

    static Comparison of(String word) {
      for (Comparison one : values()) if (one.word.equals(word)) return one;
      throw new IllegalArgumentException("where: unknown comparison '" + word + "'");
    }
  }

  public record Condition(String property, Comparison comparison, JsonNode value) {}

  /** A question with what the rule was told. The write takes place only if the answer is still the same. */
  public record Answered(Question question, JsonNode answer) {
    public boolean isStill(JsonNode now) {
      if (now == null) return false;
      return answer.isNumber() && now.isNumber()
          ? answer.decimalValue().compareTo(now.decimalValue()) == 0 : answer.equals(now);
    }
  }

  /** The port of a storage adapter that knows the items of the other resources of its file. */
  public interface Answers {
    /** Null means that the item which a reference names does not exist. */
    JsonNode answer(Question question);
  }

}
