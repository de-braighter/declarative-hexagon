import java.io.IOException;
import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes the tables of Unicode 3.2 that Java's IDN reads, as the Node.js build needs them to judge an email's domain
 * beyond ASCII as Java does: the code points that IDN refuses in any label, and those of the bidi classes R and AL, and
 * L, of RFC 3454 tables D.1 and D.2. Each table is learnt from IDN itself, one code point at a time, so it holds what
 * the JDK that runs this does. The letters of ASCII are of class L too. Run it from the root of the repository with
 * {@code java conformance/http/idn/WriteIdnTables.java node/rest/src/formats/idn-tables.txt}.
 */
public class WriteIdnTables {
  private static final int FIRST_BEYOND_ASCII = 0x80;
  private static final int FIRST_LETTER = 0x41;
  private static final String RIGHT_TO_LEFT = "\u05d0";

  public static void main(String[] args) throws IOException {
    List<int[]> refused = new ArrayList<>();
    List<int[]> rightToLeft = new ArrayList<>();
    List<int[]> leftToRight = new ArrayList<>();
    for (int point = FIRST_LETTER; point <= Character.MAX_CODE_POINT; point++) {
      String sign = Character.toString(point);
      boolean isAcceptedAlone = isAccepted(sign);
      boolean isAcceptedAfterLetter = isAccepted("a" + sign);
      boolean isAcceptedBetweenRightToLeft = isAccepted(RIGHT_TO_LEFT + sign + RIGHT_TO_LEFT);
      // IDN refuses a sign in any label only where no context takes it: a sign that nameprep maps to nothing leaves an
      // empty label alone, and one that it maps to a mark after a letter of class R breaks the bidi rule alone.
      if (!isAcceptedAlone && !isAcceptedAfterLetter && !isAcceptedBetweenRightToLeft) {
        if (point >= FIRST_BEYOND_ASCII) add(refused, point);
      } else if (!isAcceptedAlone) {
        continue;
      } else if (isSelfPrepared(sign) && !isAcceptedAfterLetter) add(rightToLeft, point);
      else if (isSelfPrepared(sign) && !isAcceptedBetweenRightToLeft) add(leftToRight, point);
    }
    String text = "refused " + rangesOf(refused) + "\nright-to-left " + rangesOf(rightToLeft) + "\nleft-to-right "
        + rangesOf(leftToRight) + "\n";
    Files.writeString(Path.of(args[0]), text, StandardCharsets.UTF_8);
  }

  private static boolean isAccepted(String label) {
    try {
      IDN.toASCII(label);
      return true;
    } catch (RuntimeException refused) {
      return false;
    }
  }

  /** Whether a sign is its own prepared form, so its class is that of the sign itself. */
  private static boolean isSelfPrepared(String sign) {
    return IDN.toUnicode(IDN.toASCII(sign)).equals(sign);
  }

  private static void add(List<int[]> ranges, int point) {
    int[] last = ranges.isEmpty() ? null : ranges.get(ranges.size() - 1);
    if (last != null && last[1] == point - 1) last[1] = point;
    else ranges.add(new int[] {point, point});
  }

  private static String rangesOf(List<int[]> ranges) {
    StringBuilder text = new StringBuilder();
    for (int[] range : ranges) {
      if (!text.isEmpty()) text.append(' ');
      text.append(Integer.toHexString(range[0]));
      if (range[1] != range[0]) text.append('-').append(Integer.toHexString(range[1]));
    }
    return text.toString();
  }
}
