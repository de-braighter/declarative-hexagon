package cloud.debraighter.hexagon;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a caller says in the header If-Match: the versions it knows.
 *
 * @param revisions the revisions behind the tags. Empty with any set, and empty if only weak tags were given
 * @param any whether the caller accepts every version, as * does
 */
public record Tags(List<String> revisions, boolean any) {
  /** One tag of a list, as RFC 9110 defines it. A weak one never matches here. */
  private static final Pattern TAG = Pattern.compile("[ \\t]*(W/)?\"([\\x21\\x23-\\x7E\\x80-\\xFF]*)\"[ \\t]*(,|$)");

  public Tags {
    revisions = List.copyOf(revisions);
  }

  /** Accepts this version and no other. */
  public static Tags only(String revision) {
    return new Tags(List.of(revision), false);
  }

  public static String of(String revision) {
    return '"' + revision + '"';
  }

  /** Reads the header. Null if there is none. */
  public static Tags read(String header) {
    if (header == null) return null;
    if (header.strip().equals("*")) return new Tags(List.of(), true);
    List<String> revisions = new ArrayList<>();
    Matcher tag = TAG.matcher(header);
    int end = 0;
    while (end < header.length() || end == 0) {
      if (!tag.find(end) || tag.start() != end) throw Problem.invalid("The header If-Match must be * or a list of tags in quotes");
      if (tag.group(1) == null) revisions.add(tag.group(2));
      end = tag.end();
    }
    return new Tags(revisions, false);
  }

  public boolean accept(String revision) {
    return any || revisions.contains(revision);
  }
}
