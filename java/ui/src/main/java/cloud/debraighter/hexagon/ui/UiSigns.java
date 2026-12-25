package cloud.debraighter.hexagon.ui;

import java.util.regex.Pattern;

/**
 * The signs that a ui.yaml must not hold, judged on its whole text, the same way in every build. Readers of YAML 1.1 and
 * 1.2 read these apart, or refuse them in one place and not in another: a sign outside the printable set of YAML, a tab,
 * a line break other than LF or CR LF, a directive and a mark that ends a document.
 */
final class UiSigns {
  private static final Pattern LINES_APART = Pattern.compile("^(?:%|\\.\\.\\.(?: |$))", Pattern.MULTILINE);

  private UiSigns() {}

  /** Whether the text holds a sign, a line break or a line that the readers of YAML read apart. */
  static boolean holdsSignsApart(String text) {
    for (int at = 0; at < text.length(); ) {
      int sign = text.codePointAt(at);
      if (!isPlain(sign) || sign == '\r' && !text.startsWith("\n", at + 1)) return true;
      at += Character.charCount(sign);
    }
    return LINES_APART.matcher(text).find();
  }

  /** Whether a sign may stand in the file: LF, CR, the printable signs of YAML 1.1 apart from U+0085, U+2028 and U+2029. */
  private static boolean isPlain(int sign) {
    return sign == '\n' || sign == '\r' || sign >= 0x20 && sign <= 0x7E
        || sign >= 0xA0 && sign <= 0xD7FF && sign != 0x2028 && sign != 0x2029
        || sign >= 0xE000 && sign <= 0xFFFD || sign >= 0x10000;
  }
}
