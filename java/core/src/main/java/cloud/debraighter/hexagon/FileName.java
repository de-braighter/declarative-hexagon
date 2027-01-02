package cloud.debraighter.hexagon;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** The name under which a caller saves a document or a file. */
public final class FileName {
  private static final int LONGEST_NAME = 100;
  /** The signs that a name of a file may not hold on one system or another, and the control signs. */
  private static final Pattern FORBIDDEN_SIGNS = Pattern.compile("[\\x00-\\x1f\\x7f\"*/:;<>?\\\\|]");
  private static final Pattern LONE_SURROGATE = Pattern.compile("[\\ud800-\\udfff]");
  private static final String SIGNS_LEFT_PLAIN = "-_.~";

  private FileName() {}

  /**
   * The header Content-Disposition of a document that a caller saves as a file, named by the title of the document. A
   * title is text of the item, so only encoded signs of it reach the header, as RFC 8187 writes them.
   */
  public static String disposition(String title, String extension) {
    String plain = "attachment; filename=\"document." + extension + "\"";
    String name = safe(title);
    return name.isEmpty() ? plain : plain + "; filename*=UTF-8''" + encoded(name) + "." + extension;
  }

  /** The same for a file that somebody has uploaded, under the name that it came with. */
  static String disposition(String written) {
    String name = safe(written);
    return name.isEmpty() ? "attachment" : "attachment; filename*=UTF-8''" + encoded(name);
  }

  /** A name that every system takes, or an empty one. */
  private static String safe(String title) {
    String wellFormed = LONE_SURROGATE.matcher(title).replaceAll("\ufffd");
    int end = wellFormed.offsetByCodePoints(0, Math.min(LONGEST_NAME, wellFormed.codePointCount(0, wellFormed.length())));
    return FORBIDDEN_SIGNS.matcher(wellFormed.substring(0, end)).replaceAll(" ").replaceAll("^ +| +$", "");
  }

  private static String encoded(String name) {
    StringBuilder encoded = new StringBuilder();
    for (byte one : name.getBytes(StandardCharsets.UTF_8)) {
      char sign = (char) (one & 0xff);
      if (sign < 0x80 && (Character.isLetterOrDigit(sign) || SIGNS_LEFT_PLAIN.indexOf(sign) >= 0)) encoded.append(sign);
      else encoded.append(String.format("%%%02X", (int) sign));
    }
    return encoded.toString();
  }
}
