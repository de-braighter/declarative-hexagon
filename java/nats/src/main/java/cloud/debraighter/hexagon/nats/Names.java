package cloud.debraighter.hexagon.nats;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** The names that NATS knows things by. */
public final class Names {
  /** What NATS takes for an address: words with dots between them, without its wildcards and its own beginning. */
  private static final Pattern ADDRESS = Pattern.compile("(?!\\$)[^\\s.*>]+(\\.[^\\s.*>]+)*");
  private static final int LONGEST_READABLE = 120;
  private static final int HASH_SIGNS = 12;

  private Names() {}

  /** What the address of a channel has to be for NATS, or null if it is that. */
  public static String problemOf(String channel) {
    return ADDRESS.matcher(channel).matches() ? null : "the broker cannot carry the channel '" + channel
        + "': NATS needs words with dots between them, without spaces, * and >";
  }

  /**
   * The name under which the broker remembers how far a receiver is. It is the same after every start and in both
   * builds, so an application goes on where it was. NATS allows few signs, so a hash keeps two receivers apart whose
   * readable names are the same.
   */
  public static String consumer(String application, String subscription) {
    String whole = application + " " + subscription;
    String readable = whole.replaceAll("[^A-Za-z0-9]+", "-");
    return readable.substring(0, Math.min(readable.length(), LONGEST_READABLE)) + "-" + hash(whole).substring(0, HASH_SIGNS);
  }

  private static String hash(String text) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e); // every Java has it
    }
  }
}
