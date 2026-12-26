package cloud.debraighter.hexagon;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.ScalarEvent;

/**
 * What the readers of YAML 1.1 and 1.2 read apart, so every build refuses it in a weave file and a contract: a tag,
 * such as {@code !!str} or the plain {@code !}, an alias as a key, and a line broken by U+0085, U+2028 or
 * U+2029. Jackson reads YAML 1.1 and the Node.js build YAML 1.2, so such a file would mean two things.
 */
public final class YamlVersions {
  private static final Pattern BREAKS_BEYOND_ASCII = Pattern.compile("[\\u0085\\u2028\\u2029]");

  private YamlVersions() {}

  /** Throws where the file holds what the readers read apart; a file that is no UTF-8 is left to the reader. */
  public static void check(Path file) throws IOException {
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (CharacterCodingException notUtf8) {
      return;
    }
    if (BREAKS_BEYOND_ASCII.matcher(text).find()) {
      throw new IOException(file + ": a line breaks at a sign that YAML 1.1 and 1.2 read apart");
    }
    if (holdsTagsOrAliasKeys(text)) {
      throw new IOException(file + ": a tag or an alias as a key, which the readers of YAML read apart");
    }
  }

  /** What an open collection awaits next. */
  private enum Awaits { KEY, VALUE, ITEM }

  /** Whether the first document names a type by a tag, or uses an alias as a key; what follows it is never read. */
  private static boolean holdsTagsOrAliasKeys(String text) {
    Deque<Awaits> open = new ArrayDeque<>();
    try {
      for (Event event : new Yaml().parse(new StringReader(text))) {
        if (event.is(Event.ID.DocumentEnd)) return false;
        if (isTagged(event) || event.is(Event.ID.Alias) && open.peek() == Awaits.KEY) return true;
        follow(event, open);
      }
    } catch (RuntimeException unreadable) {
      // The reader names what it cannot read in its own words.
      return false;
    }
    return false;
  }

  private static boolean isTagged(Event event) {
    String tag = event instanceof ScalarEvent scalar ? scalar.getTag()
        : event instanceof CollectionStartEvent collection ? collection.getTag() : null;
    // SnakeYAML reads !<!> and !<%21> as the plain !, which the reader of YAML 1.2 reads apart, so every tag counts.
    return tag != null;
  }

  private static void follow(Event event, Deque<Awaits> open) {
    if (event.is(Event.ID.MappingStart)) {
      open.push(Awaits.KEY);
    } else if (event.is(Event.ID.SequenceStart)) {
      open.push(Awaits.ITEM);
    } else if (event.is(Event.ID.Scalar) || event.is(Event.ID.Alias)) {
      complete(open);
    } else if (event.is(Event.ID.MappingEnd) || event.is(Event.ID.SequenceEnd)) {
      open.pop();
      complete(open);
    }
  }

  /** A node is whole: a mapping that awaited its key now awaits the value, and the other way round. */
  private static void complete(Deque<Awaits> open) {
    Awaits awaited = open.peek();
    if (awaited == Awaits.KEY || awaited == Awaits.VALUE) {
      open.pop();
      open.push(awaited == Awaits.KEY ? Awaits.VALUE : Awaits.KEY);
    }
  }
}
