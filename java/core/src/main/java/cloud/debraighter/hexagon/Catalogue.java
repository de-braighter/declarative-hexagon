package cloud.debraighter.hexagon;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * What can fill the open places of an application, by name. An open place asks for a contract, such as
 * {@link Description#STORE}, and every offer says which contract it keeps. The weave file chooses among
 * them with set and never names a class.
 */
public final class Catalogue {
  /** @param aspect gives the aspect for one part, asked with the name of the part, or "" for the file itself */
  record Offer(String contract, Function<String, Aspect> aspect) {}

  final Map<String, Offer> offers = new TreeMap<>();

  /**
   * Offers something under a name.
   *
   * @param contract the contract it keeps: {@link Description#HTTP}, {@link Description#BROKER} or {@link Description#STORE}
   * @param aspect gives the aspect for one part. A store is asked once for every part, so each can keep its own
   */
  public Catalogue offer(String name, String contract, Function<String, Aspect> aspect) {
    if (!Description.CONTRACTS.contains(contract)) {
      throw new IllegalArgumentException("'" + contract + "' is no contract of an open place, known are " + Description.CONTRACTS);
    }
    offers.put(name, new Offer(contract, aspect));
    return this;
  }
}
