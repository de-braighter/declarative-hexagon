package cloud.debraighter.hexagon.documents;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * How a locale writes a number and a day. The table schema/document-locales.json is data, the same for every
 * implementation, so that no text of a document follows the locale data of the Java that happens to build it.
 */
final class LocaleForms {
  private static final String TABLE = "/document-locales.json";
  private static final Pattern TAG = Pattern.compile("[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*");
  private static final Map<String, Form> FORMS_BY_LOCALE = read();

  private LocaleForms() {}

  /**
   * {@code digits} are the ten digits from zero, each a code point. {@code first} is the size of the group before
   * the decimal point and {@code next} that of each group before it. A number is grouped once the digits before its
   * first group are {@code least} at least. A percentage has sizes of its own, since some locales group it in
   * another way. {@code day} holds {d}, {m} and {y}.
   */
  record Form(int[] digits, String group, String decimal, Sizes sizes, String minus, String percent, String percentEnd, Sizes percentSizes, String day) {}

  /** The sizes of the groups of a number. */
  record Sizes(int first, int next, int least) {}

  private static Sizes sizes(JsonNode form, String first, String next, String least) {
    return new Sizes(form.get(first).asInt(), form.get(next).asInt(), form.get(least).asInt());
  }

  private static Form form(JsonNode form) {
    return new Form(form.get("digits").asText().codePoints().toArray(), form.get("group").asText(), form.get("decimal").asText(),
        sizes(form, "first", "next", "least"), form.get("minus").asText(), form.get("percent").asText(), form.get("percentEnd").asText(),
        sizes(form, "percentFirst", "percentNext", "percentLeast"), form.get("day").asText());
  }

  private static Map<String, Form> read() {
    try (InputStream stream = LocaleForms.class.getResourceAsStream(TABLE)) {
      JsonNode table = new ObjectMapper().readTree(stream);
      Map<String, Form> formsByName = new HashMap<>();
      table.get("forms").fields().forEachRemaining(named -> formsByName.put(named.getKey(), form(named.getValue())));
      Map<String, Form> formsByLocale = new HashMap<>();
      table.get("locales").fields().forEachRemaining(named -> formsByLocale.put(named.getKey(), formsByName.get(named.getValue().asText())));
      return formsByLocale;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The form of the tag, or of the nearest tag without its last part that the table holds. */
  private static Form known(String tag) {
    Form form = FORMS_BY_LOCALE.get(tag);
    int cut = tag.lastIndexOf('-');
    return form != null || cut < 0 ? form : known(tag.substring(0, cut));
  }

  /**
   * The form of a locale. A text that is no language tag is refused, and so is a language that the table does not
   * hold, since no runtime may fill the gap with data of its own.
   */
  static Form of(Object locale) {
    String tag = String.valueOf(locale);
    if (!TAG.matcher(tag).matches()) throw new IllegalArgumentException("theme: locale \"" + tag + "\" is not a language tag");
    Form form = known(tag.toLowerCase(Locale.ROOT));
    if (form == null) throw new IllegalArgumentException("theme: locale \"" + tag + "\" is not among the locales that a document can be written in");
    return form;
  }
}
