package cloud.debraighter.hexagon.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Each scan of LinearFormats judges every short text as networknt's pattern does, and a mebibyte at once. */
class LinearFormatsTest {
  private static final int LONGEST = 6;
  private static final int MEBIBYTE = 1 << 20;
  private static final Duration AT_ONCE = Duration.ofSeconds(1);

  @Test
  void eachScanJudgesEveryShortTextAsItsPattern() {
    agrees("\\s*(.+?):\\s*([^;]+);?", Styles::isStyle, " \n\u0085:;a");
    agrees(Milliseconds.UTC_MILLISECOND, Milliseconds::isUtcMillisecond, "01.a");
    agrees(Hostnames.HOSTNAME, Hostnames::isHostname, "aZ9-._");
    agrees(JsonPointers.JSON_POINTER, JsonPointers::isJsonPointer, "/~01#");
    agrees(JsonPointers.RELATIVE_JSON_POINTER, JsonPointers::isRelativeJsonPointer, "019/~#");
    agrees(UriTemplates.PATTERN, UriTemplates::isUriTemplate, "{}a.%4:1*,+\u007f");
    agrees(Colors.PATTERN, Colors::isColor, "rgb(1%, 0)");
  }

  @Test
  void theSplitOfAnEmailIsThatOfApachesPattern() {
    Pattern split = Pattern.compile("^(.+)@(\\S+)$");
    for (String text : textsOf("a@ \n\u0085", LONGEST + 1)) {
      var matcher = split.matcher(text);
      int at = matcher.matches() ? matcher.end(1) : -1;
      assertEquals(at, EmailAddresses.atOf(text), () -> "the text " + text);
    }
  }

  @Test
  void eachScanReadsAMebibyteAtOnce() {
    assertTimeoutPreemptively(AT_ONCE, () -> {
      assertTrue(Styles.isStyle("a:" + " ".repeat(MEBIBYTE) + "x"));
      assertTrue(Milliseconds.isUtcMillisecond("1".repeat(MEBIBYTE)));
      assertTrue(Hostnames.isHostname("a.".repeat(MEBIBYTE / 2) + "a"));
      assertTrue(JsonPointers.isJsonPointer("/a".repeat(MEBIBYTE / 2)));
      assertTrue(JsonPointers.isRelativeJsonPointer("0" + "/a".repeat(MEBIBYTE / 2)));
      assertTrue(UriTemplates.isUriTemplate("{" + "a.".repeat(MEBIBYTE / 2) + "a}"));
      assertTrue(Colors.isColor("rgb(" + "1%".repeat(MEBIBYTE / 2) + ",1%,1%)"));
      assertEquals(-1, EmailAddresses.atOf("@".repeat(MEBIBYTE) + " "));
    });
  }

  @Test
  void anEmailOfALongDomainInUnicodeIsJudgedAtOnce() {
    EmailAddresses emails = new EmailAddresses();
    assertTimeoutPreemptively(AT_ONCE, () -> {
      assertTrue(!emails.isValid("a@" + "\u00e9.".repeat(MEBIBYTE / 2) + "com"));
      assertTrue(!emails.isValid("a@" + "\ufb01".repeat(MEBIBYTE)));
      assertTrue(!emails.isValid("a@\u00e9" + "\u0301".repeat(MEBIBYTE) + ".com"));
      assertTrue(emails.isValid("a@b" + "\u00ad".repeat(MEBIBYTE) + ".com"));
    });
  }

  private static void agrees(String regex, Predicate<String> scan, String signs) {
    Pattern pattern = Pattern.compile(regex);
    for (String text : textsOf(signs, LONGEST)) {
      assertEquals(pattern.matcher(text).matches(), scan.test(text), () -> regex + " on " + text);
    }
  }

  /** Every text of some signs up to a length. */
  private static List<String> textsOf(String signs, int longest) {
    List<String> texts = new ArrayList<>(List.of(""));
    List<String> last = List.of("");
    for (int length = 1; length <= longest; length++) {
      List<String> next = new ArrayList<>();
      for (String text : last) for (char sign : signs.toCharArray()) next.add(text + sign);
      texts.addAll(next);
      last = next;
    }
    return texts;
  }
}
