package cloud.debraighter.hexagon.rest;

import com.networknt.org.apache.commons.validator.routines.EmailValidator;

/**
 * The email check of networknt 1.5.9, Apache's {@code EmailValidator(true, true)} that reads an IPv6 address in
 * brackets, but for two points. It splits an address at its {@code @} by a scan: Apache's pattern {@code ^(.+)@(\S+)$}
 * backtracks for a time that grows with the square of a text of many {@code @}, 28 seconds for 100,000. And a domain
 * that Java's {@code IDN} throws for, such as a label of more than 1,000 signs, is no domain instead of an error. A
 * domain in Unicode that no ASCII form of 253 signs can hold is refused before {@code IDN} prepares it, whose time
 * grows with the whole domain: more than 127 labels, or a label too long for any label of 63 signs.
 */
final class EmailAddresses extends EmailValidator {
  private static final long serialVersionUID = 1L;
  private static final String IPV6_TAG = "IPv6:";
  /** More labels than a domain of 253 signs in ASCII can hold, each of one sign and a dot. */
  private static final int MOST_LABELS = 127;
  /**
   * NFKC composes at most four code points into one, so a label of more than four times 63 can never fit; this counts
   * eight times over, and in chars, to be safe.
   */
  private static final int MOST_LABEL_CHARS = 63 * 8 * 2;
  /** The dots that {@code IDN} splits labels at. */
  private static final String DOTS = ".\u3002\uFF0E\uFF61";
  /** Table B.1 of RFC 3454, the signs that nameprep maps to nothing. */
  private static final String MAPPED_TO_NOTHING =
      "\u00AD\u034F\u1806\u180B\u180C\u180D\u200B\u200C\u200D\u2060\uFE00\uFE01\uFE02\uFE03\uFE04\uFE05\uFE06"
          + "\uFE07\uFE08\uFE09\uFE0A\uFE0B\uFE0C\uFE0D\uFE0E\uFE0F\uFEFF";

  EmailAddresses() {
    super(true, true);
  }

  @Override
  public boolean isValid(String email) {
    if (email == null || email.endsWith(".")) return false;
    int at = atOf(email);
    return at > 0 && isValidUser(email.substring(0, at)) && isValidDomain(email.substring(at + 1));
  }

  @Override
  protected boolean isValidDomain(String domain) {
    String untagged = domain.startsWith("[" + IPV6_TAG) ? domain.replace(IPV6_TAG, "") : domain;
    if (!untagged.startsWith("[") && isBeyondAnyDomain(untagged)) return false;
    try {
      return super.isValidDomain(untagged);
    } catch (RuntimeException tooLong) {
      // IDN.toASCII throws a bare RuntimeException for a long label, which Apache's DomainValidator lets through.
      return false;
    }
  }

  /** Whether a domain holds more labels, or a longer label, than any domain in ASCII can hold. */
  static boolean isBeyondAnyDomain(String domain) {
    int labels = 1;
    int chars = 0;
    for (int place = 0; place < domain.length(); place++) {
      char sign = domain.charAt(place);
      if (DOTS.indexOf(sign) != -1) {
        labels++;
        chars = 0;
      } else if (MAPPED_TO_NOTHING.indexOf(sign) == -1) {
        chars++;
      }
      if (labels > MOST_LABELS || chars > MOST_LABEL_CHARS) return true;
    }
    return false;
  }

  /**
   * The place of the {@code @} that the pattern {@code ^(.+)@(\S+)$} splits a text at, or -1: the last {@code @}
   * before the first line end, with a sign before it, at least one after it, and no blank after it.
   */
  static int atOf(String text) {
    int firstLineEnd = firstLineEndOf(text);
    int latest = Math.min(firstLineEnd == -1 ? text.length() : firstLineEnd, text.length() - 2);
    int at = latest < 0 ? -1 : text.lastIndexOf('@', latest);
    return at > 0 && at > lastBlankOf(text) ? at : -1;
  }

  private static int firstLineEndOf(String text) {
    for (int place = 0; place < text.length(); place++) if (JavaText.isLineEnd(text.charAt(place))) return place;
    return -1;
  }

  private static int lastBlankOf(String text) {
    for (int place = text.length() - 1; place >= 0; place--) if (JavaText.isBlank(text.charAt(place))) return place;
    return -1;
  }
}
