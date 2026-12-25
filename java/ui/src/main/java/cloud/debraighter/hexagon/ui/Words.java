package cloud.debraighter.hexagon.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The page's own words in the words of ui.yaml, by their English words. The schema of ui.yaml names every word that
 * there is; here a word may only name the values that its English words put in. A member of the wrong form is left
 * out, since the schema names it already.
 */
final class Words {
  private static final Pattern PUT_IN = Pattern.compile("\\{([a-z]+)\\}");

  private final JsonNode words;

  Words(JsonNode differences) {
    this.words = differences.path("words");
  }

  /** The words for the English words, or these themselves. */
  String of(String english) {
    JsonNode own = words.path(english);
    return own.isTextual() ? own.asText() : english;
  }

  /** Puts the language and the words into the view, each only if ui.yaml names it. */
  void put(ObjectNode view, JsonNode differences, List<String> problems) {
    JsonNode language = differences.path("language");
    if (language.isTextual()) view.put("language", language.asText());
    if (!words.isObject()) return;
    ObjectNode shown = view.putObject("words");
    words.fields().forEachRemaining(word -> {
      if (!word.getValue().isTextual()) return;
      Set<String> known = putInOf(word.getKey());
      for (String name : putInOf(word.getValue().asText())) {
        if (!known.contains(name)) {
          problems.add("ui: words: '" + word.getKey() + "' names {" + name + "}, which the page does not put in");
        }
      }
      shown.put(word.getKey(), word.getValue().asText());
    });
  }

  private static Set<String> putInOf(String text) {
    Set<String> names = new LinkedHashSet<>();
    Matcher matcher = PUT_IN.matcher(text);
    while (matcher.find()) names.add(matcher.group(1));
    return names;
  }
}
