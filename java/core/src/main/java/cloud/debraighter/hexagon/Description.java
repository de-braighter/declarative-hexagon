package cloud.debraighter.hexagon;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * What an application says about itself to the outside, whether it is one weave file or made of others.
 * Everything is offered unless the weave file hides it. A message that is sent and received inside is
 * connected there, so nobody outside has to bring it.
 *
 * @param calls the calls it answers, such as POST /loans/{id}/approve
 * @param sends the addresses of the messages it sends
 * @param needs the messages it receives and nobody inside sends
 * @param wired who sends to whom inside, for a reader
 * @param hidden the calls that exist inside and are not offered
 * @param open what somebody has to bring before the application can run: http for the calls, broker for
 *     the messages, a store, and signIn where a call asks for a person. All parts share http, the broker and
 *     the sign-in, and every part keeps a store of its own, such as library.store
 * @param shapes the fields of the item behind every call, and of every message by its address
 */
public record Description(SortedSet<String> calls, SortedSet<String> sends, List<Need> needs, List<String> wired,
    SortedSet<String> hidden, SortedSet<String> open, Map<String, Shape> shapes) {

  /**
   * The fields of an item or a message, as far as two contracts are compared.
   *
   * @param types the type of every field by its name, with its format, such as string or string:date
   * @param required the fields a sender has to give. A field the application fills itself is not among them
   */
  public record Shape(Map<String, String> types, Set<String> required) {
    static Shape of(JsonNode schema) {
      Map<String, String> types = new TreeMap<>();
      Set<String> required = new TreeSet<>();
      schema.path("properties").fields().forEachRemaining(field -> types.put(field.getKey(),
          Resource.type(field.getValue()) + (field.getValue().hasNonNull("format") ? ":" + field.getValue().get("format").asText() : "")));
      schema.path("required").forEach(name -> {
        if (!schema.path("properties").path(name.asText()).path("readOnly").asBoolean()) required.add(name.asText());
      });
      return new Shape(types, required);
    }
  }

  public static final String HTTP = "http";
  public static final String BROKER = "broker";
  public static final String STORE = "store";
  /** Named as the contract names it, in security. */
  public static final String SIGN_IN = "signIn";
  /** The contracts an open place can ask for. A place is named after its contract, with the names of the parts before it. */
  public static final List<String> CONTRACTS = List.of(HTTP, BROKER, STORE, SIGN_IN);

  /** Whether an application has the place once, however many parts it is made of. */
  static boolean shared(String place) {
    return place.equals(HTTP) || place.equals(BROKER) || place.equals(SIGN_IN);
  }

  /** The contract an open place asks for: store for library.store. */
  public static String contract(String place) {
    return place.substring(place.lastIndexOf('.') + 1);
  }

  /**
   * A message the application receives from the outside.
   *
   * @param address the address of its channel
   * @param by the resource that receives it, with the names of the parts around it
   * @param call the call that does the same as the message
   * @param explicit what the weave file says with required, or null if it says nothing
   */
  public record Need(String address, String by, String call, Boolean explicit) {}

  /** What was hidden or connected, to be said once more one level up. */
  private record Sent(String address, String by) {}

  /**
   * Whether the message is the receiver's own: sent by the resource that receives it, or by the part it lies in.
   * A resource's own message never feeds it, and a part has judged that already, so one level up it holds too.
   */
  private static boolean isOwn(Sent sent, Need need) {
    return need.by().equals(sent.by()) || need.by().startsWith(sent.by() + " ");
  }

  /**
   * The addresses that somebody outside must send. A message is required exactly when what it does cannot
   * be done by a call the application offers, unless the weave file says otherwise.
   */
  public SortedSet<String> required() {
    TreeSet<String> required = new TreeSet<>();
    needs.stream().filter(this::required).forEach(need -> required.add(need.address()));
    return required;
  }

  /** The addresses the application listens to and can do without. */
  public SortedSet<String> optional() {
    TreeSet<String> optional = new TreeSet<>();
    needs.forEach(need -> optional.add(need.address()));
    optional.removeAll(required());
    return optional;
  }

  private boolean required(Need need) {
    return need.explicit() != null ? need.explicit() : !calls.contains(need.call());
  }

  /**
   * What is missing for this application to stand where the contract is asked for. It fits when it offers
   * at least what the contract offers, and needs at most what the contract needs or listens to.
   */
  public List<String> breaks(Description contract) {
    List<String> breaks = new ArrayList<>();
    contract.calls().stream().filter(call -> !calls.contains(call))
        .forEach(call -> breaks.add("the contract offers " + call + ", and this application does not"));
    contract.sends().stream().filter(address -> !sends.contains(address))
        .forEach(address -> breaks.add("the contract sends " + address + ", and this application does not"));
    required().stream().filter(address -> contract.needs().stream().noneMatch(need -> need.address().equals(address)))
        .forEach(address -> breaks.add("this application needs " + address + ", and the contract does not say that anybody has to send it"));
    for (String call : contract.calls()) {
      Shape asked = contract.shapes().get(call);
      Shape given = shapes.get(call);
      if (asked == null || given == null || !calls.contains(call)) continue;
      fields(asked, given, call, breaks);
      // Only a call that takes an item can ask its caller for more.
      if (call.startsWith("POST ") && !call.contains("{id}") || call.startsWith("PUT ")) {
        given.required().stream().filter(field -> !asked.required().contains(field))
            .forEach(field -> breaks.add("this application requires '" + field + "' for " + call + ", and the contract does not"));
      }
    }
    for (String address : contract.sends()) {
      Shape asked = contract.shapes().get(address);
      Shape given = shapes.get(address);
      if (asked != null && given != null && sends.contains(address)) fields(asked, given, "the message " + address, breaks);
    }
    for (Need need : needs) {
      Shape carried = contract.shapes().get(need.address());
      Shape expected = shapes.get(need.address());
      if (carried == null || expected == null) continue;
      expected.required().stream().filter(field -> !carried.types().containsKey(field))
          .forEach(field -> breaks.add("this application requires '" + field + "' in the message " + need.address()
              + ", and the contract does not carry it"));
    }
    return breaks;
  }

  /** Who stands in for a contract has to give every field the contract promises, in the same type. */
  private static void fields(Shape asked, Shape given, String where, List<String> breaks) {
    asked.types().forEach((field, type) -> {
      String has = given.types().get(field);
      if (has == null) {
        breaks.add("the contract has '" + field + "' in " + where + ", and this application does not");
      } else if (!has.equals(type)) {
        breaks.add("'" + field + "' in " + where + " is " + type + " in the contract and " + has + " in this application");
      }
    });
  }

  /** The call of an operation on a resource, as a contract writes it. */
  public static String call(String path, Operation<?, ?> operation) {
    return operation.method.toUpperCase() + " " + path + (operation.onItem ? "/{id}" : "")
        + (operation.action ? "/" + operation.segment() : "");
  }

  /**
   * Describes a weave file.
   *
   * @param parts the descriptions of its parts by name
   * @param problems receives what does not fit
   */
  static Description of(Declarations declarations, Map<String, Description> parts, List<String> problems) {
    TreeSet<String> calls = new TreeSet<>();
    TreeSet<String> hidden = new TreeSet<>();
    List<Sent> sent = new ArrayList<>();
    List<Need> received = new ArrayList<>();
    TreeSet<String> open = new TreeSet<>();
    Map<String, Shape> shapes = new TreeMap<>();

    declarations.resources().values().forEach(resource -> {
      List<Operation<?, ?>> offered = new ArrayList<>(resource.operations());
      resource.togethers().forEach(together -> offered.add(together.operation()));
      if (resource.http()) offered.forEach(operation -> calls.add(call(resource.path(), operation)));
      if (resource.http() && resource.schema() != null) {
        offered.forEach(operation -> shapes.put(call(resource.path(), operation), Shape.of(resource.schema())));
      }
      if (resource.http()) open.add(HTTP);
      if (resource.asksForPerson()) open.add(SIGN_IN);
      if (!resource.receive().isEmpty() || !resource.send().isEmpty()) open.add(BROKER);
      open.add(STORE);
      resource.send().values().forEach(address -> sent.add(new Sent(address, resource.path())));
      Map<String, Boolean> says = declarations.required().getOrDefault(resource.path(), Map.of());
      resource.receive().forEach((address, does) -> received.add(new Need(address, resource.path(),
          call(resource.path(), Operation.named(Operation.capitalized(does))), says.get(address))));
    });
    declarations.channels().forEach((address, channel) -> {
      if (channel.payload() != null) shapes.put(address, Shape.of(channel.payload()));
    });
    parts.forEach((name, part) -> {
      String at = declarations.parts().get(name).at();
      String place = at == null ? "" : at;
      part.calls().forEach(call -> calls.add(moved(call, place)));
      part.shapes().forEach((key, shape) -> shapes.putIfAbsent(key.contains(" ") ? moved(key, place) : key, shape));
      part.hidden().forEach(call -> hidden.add(moved(call, place)));
      part.sends().forEach(address -> sent.add(new Sent(address, name)));
      part.open().forEach(slot -> open.add(shared(slot) ? slot : name + "." + slot));
      // A part that is only asked for is a place of its own, until a weave file sets who keeps the contract.
      if (declarations.parts().get(name).open()) open.add(name);
      // Whether a part needs a message is the part's affair, so its answer stands one level up.
      part.needs().forEach(need -> received.add(new Need(need.address(), name + " " + need.by(), moved(need.call(), place),
          part.required(need))));
    });

    // What the weave file fills is open no more, so nobody further out can fill it a second time.
    for (String place : declarations.set().keySet()) {
      if (!open.remove(place)) problems.add("set: there is no open place '" + place + "', open are " + open);
    }

    // A contract has no inside, so there is nothing to bring.
    if (declarations.contract()) {
      if (!declarations.set().isEmpty()) problems.add("set: a contract has no inside, so it has no place to fill");
      open.clear();
    }

    List<String> wired = new ArrayList<>();
    List<Need> needs = new ArrayList<>();
    for (Need need : received) {
      List<Sent> senders = sent.stream().filter(one -> one.address().equals(need.address()) && !isOwn(one, need)).toList();
      senders.forEach(sender -> wired.add(sender.by() + " -> " + need.address() + " -> " + need.by()));
      if (senders.isEmpty()) needs.add(need);
    }
    TreeSet<String> sends = new TreeSet<>();
    sent.forEach(one -> sends.add(one.address()));

    // Calls first, so that a message is judged by the calls that are left.
    List<String> addresses = new ArrayList<>();
    for (String entry : declarations.hide()) {
      if (!entry.startsWith("/") && !entry.contains(" ")) {
        addresses.add(entry);
        continue;
      }
      List<String> gone = calls.stream().filter(call -> {
        String path = call.substring(call.indexOf(' ') + 1);
        return call.equals(entry) || path.equals(entry) || path.startsWith(entry + "/");
      }).toList();
      if (gone.isEmpty()) problems.add("hide: '" + entry + "' matches no call");
      gone.forEach(calls::remove);
      hidden.addAll(gone);
    }
    Description before = new Description(calls, sends, needs, wired, hidden, open, shapes);
    for (String address : addresses) {
      List<Need> gone = needs.stream().filter(need -> need.address().equals(address)).toList();
      if (!sends.remove(address) && gone.isEmpty()) problems.add("hide: '" + address + "' matches no message");
      gone.stream().filter(before::required).forEach(need -> problems.add("hide: '" + address + "' is hidden, but "
          + need.by() + " needs it and nobody inside sends it"));
      needs.removeAll(gone);
    }
    return before;
  }

  private static String moved(String call, String place) {
    int space = call.indexOf(' ');
    return call.substring(0, space + 1) + place + call.substring(space + 1);
  }
}
