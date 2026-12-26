package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.Description.Need;
import cloud.debraighter.hexagon.Description.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Whether two applications mean the same by the messages between them. Each reads its own contracts, and the one
 * that receives a message often holds a copy of the channel, which grows old when the sender changes.
 *
 * @param shared the addresses that one sends and the other receives
 * @param problems what a receiver expects and does not get
 */
public record Agreement(List<String> shared, List<String> problems) {

  /** An application by the name that the problems call it. */
  public record Side(String name, Description description) {}

  public static Agreement between(Side one, Side other) {
    TreeSet<String> shared = new TreeSet<>();
    List<String> problems = new ArrayList<>();
    judge(one, other, shared, problems);
    judge(other, one, shared, problems);
    if (shared.isEmpty()) problems.add("neither " + one.name() + " nor " + other.name() + " receives a message that the other sends");
    return new Agreement(List.copyOf(shared), List.copyOf(problems));
  }

  private static void judge(Side sender, Side receiver, TreeSet<String> shared, List<String> problems) {
    TreeSet<String> addresses = new TreeSet<>();
    receiver.description().needs().stream().map(Need::address)
        .filter(sender.description().sends()::contains).forEach(addresses::add);
    for (String address : addresses) {
      Shape carried = sender.description().shapes().get(address);
      Shape expected = receiver.description().shapes().get(address);
      expected.required().stream().filter(field -> !carried.types().containsKey(field))
          .forEach(field -> problems.add(receiver.name() + " requires '" + field + "' in the message " + address
              + ", and " + sender.name() + " does not carry it"));
      expected.types().forEach((field, type) -> {
        String sent = carried.types().getOrDefault(field, type);
        if (!sent.equals(type)) problems.add("'" + field + "' in the message " + address + " is " + sent + " in "
            + sender.name() + " and " + type + " in " + receiver.name());
      });
    }
    shared.addAll(addresses);
  }
}
