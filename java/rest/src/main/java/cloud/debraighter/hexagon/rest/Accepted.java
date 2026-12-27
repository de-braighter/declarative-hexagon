package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.DocumentForm;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which form of an item a caller asks for in the header Accept, as RFC 9110 weighs its ranges. JSON is the form of the
 * contract that every caller understands, so it stays the answer to a caller who asks for nothing, for several forms
 * alike, or for none that is there.
 */
final class Accepted {
  private static final String JSON = "application/json";
  private static final String TOKEN = "[!#$%&'*+.^_`|~0-9A-Za-z-]+";
  /** A range such as text/*, with whatever parameters follow it. */
  private static final Pattern RANGE = Pattern.compile("(" + TOKEN + ")/(" + TOKEN + ")[ \\t]*(?:;(.*))?", Pattern.DOTALL);
  /** A weight in thousandths at most: 0, 0.5 or 1.000. */
  private static final Pattern WEIGHT = Pattern.compile("[ \\t]*[qQ]=(0(?:\\.[0-9]{0,3})?|1(?:\\.0{0,3})?)[ \\t]*");
  private static final Pattern NAMES_WEIGHT = Pattern.compile("[ \\t]*[qQ]=.*", Pattern.DOTALL);

  /** How closely a range names a media type: every type, those of one kind, or this one. */
  private static final int ANY = 0;
  private static final int KIND = 1;
  private static final int EXACT = 2;
  private static final int NONE = -1;

  private record Range(String type, String subtype, double weight) {
    int closeness(String mediaType) {
      if (mediaType.equals(type + "/" + subtype)) return EXACT;
      if (!subtype.equals("*")) return NONE;
      if (type.equals("*")) return ANY;
      return mediaType.startsWith(type + "/") ? KIND : NONE;
    }
  }

  private Accepted() {}

  /** The form that the caller prefers to JSON, or null. Of two that weigh the same, the contract's first one counts. */
  static DocumentForm of(String accept, List<DocumentForm> forms) {
    if (accept == null) return null;
    List<Range> ranges = Pattern.compile(",").splitAsStream(accept).map(Accepted::range).filter(range -> range != null).toList();
    DocumentForm chosen = null;
    double most = weight(JSON, ranges);
    for (DocumentForm form : forms) {
      double weight = weight(form.mediaType(), ranges);
      if (weight > most) {
        chosen = form;
        most = weight;
      }
    }
    return chosen;
  }

  /** The weight of the range that names the type most closely, or 0 where none does. */
  private static double weight(String mediaType, List<Range> ranges) {
    int closest = NONE;
    double weight = 0;
    for (Range range : ranges) {
      int closeness = range.closeness(mediaType);
      if (closeness > closest) {
        closest = closeness;
        weight = range.weight();
      }
    }
    return weight;
  }

  /** The range that a part of the header writes, or null where it writes none. */
  private static Range range(String written) {
    Matcher range = RANGE.matcher(written.strip());
    if (!range.matches()) return null;
    double weight = 1;
    if (range.group(3) != null) {
      for (String parameter : range.group(3).split(";")) {
        if (!NAMES_WEIGHT.matcher(parameter).matches()) continue;
        Matcher given = WEIGHT.matcher(parameter);
        if (!given.matches()) return null;
        weight = Double.parseDouble(given.group(1));
        break;
      }
    }
    return new Range(range.group(1).toLowerCase(Locale.ROOT), range.group(2).toLowerCase(Locale.ROOT), weight);
  }
}
