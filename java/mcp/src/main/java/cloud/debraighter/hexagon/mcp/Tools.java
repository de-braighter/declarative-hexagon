package cloud.debraighter.hexagon.mcp;

import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Door;
import cloud.debraighter.hexagon.Operation;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A name for each operation of the application, such as library_loans_approve. */
final class Tools {
  /** What the clients of today accept, and no more. */
  private static final int LONGEST = 64;
  private static final int MARK = 8;

  private Tools() {}

  /** The tools by name, in the order of the application. */
  static Map<String, Tool> of(List<Door.Offer> offers) {
    Map<String, Long> wanted = offers.stream().collect(Collectors.groupingBy(Tools::name, Collectors.counting()));
    Map<String, Set<Operation<?, ?>>> together = offers.stream()
        .collect(Collectors.groupingBy(Door.Offer::path, Collectors.mapping(Door.Offer::operation, Collectors.toSet())));
    Map<String, Tool> tools = new LinkedHashMap<>();
    for (Door.Offer offer : offers) {
      String name = name(offer);
      // Whoever shares a name gets a mark, all of them. So a name never means another operation than before.
      if (wanted.get(name) > 1 || name.length() > LONGEST) name = marked(name, offer, other -> tools.containsKey(other) || wanted.containsKey(other));
      tools.put(name, new Tool(name, offer, together.get(offer.path())));
    }
    return tools;
  }

  private static String name(Door.Offer offer) {
    return (offer.path().substring(1) + "_" + offer.operation().segment()).replaceAll("[^A-Za-z0-9_-]", "_");
  }

  private static String marked(String name, Door.Offer offer, Function<String, Boolean> taken) {
    String mark = fingerprint(Description.call(offer.path(), offer.operation()));
    String start = name.substring(0, Math.min(name.length(), LONGEST - MARK - 1));
    for (int from = 0; from + MARK < mark.length(); from++) {
      String marked = start + "_" + mark.substring(from, from + MARK);
      if (!taken.apply(marked)) return marked;
    }
    throw new IllegalStateException("There is no name left for " + offer.path());
  }

  private static String fingerprint(String text) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
