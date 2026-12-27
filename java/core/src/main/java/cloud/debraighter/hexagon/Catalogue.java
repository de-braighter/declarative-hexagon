package cloud.debraighter.hexagon;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * What can fill the open places of an application, by name. An open place asks for a contract, such as
 * {@link Description#STORE}, and every offer says which contract it keeps. The weave file chooses among
 * them with set and never names a class.
 *
 * <p>An offer is given in code, or it is an entry of a catalogue file. There a blueprint says which
 * settings it has, and every entry that uses another one wraps it and fills some of them: an enterprise
 * fixes what holds for everybody, a project and a place where it runs fill the rest.
 */
public final class Catalogue {
  private static final ObjectMapper YAML = YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  /** @param aspect gives the aspect for one part, asked with the name of the part, or "" for the file itself */
  record Offer(String contract, Function<String, Aspect> aspect) {}

  /**
   * An entry of a catalogue file.
   *
   * @param offers the contract a blueprint keeps
   * @param slots the settings of a blueprint by name
   * @param use the entry this one wraps
   * @param fixed settings nobody further out may change
   * @param defaults settings that hold unless somebody further out says otherwise
   * @param set settings of this entry
   * @param blocked why nobody may use this entry any more, or null
   */
  record Entry(String offers, Map<String, Slot> slots, String use, Map<String, JsonNode> fixed,
      @JsonProperty("default") Map<String, JsonNode> defaults, Map<String, JsonNode> set, String blocked) {
    Entry {
      slots = slots == null ? Map.of() : slots;
      fixed = fixed == null ? Map.of() : fixed;
      defaults = defaults == null ? Map.of() : defaults;
      set = set == null ? Map.of() : set;
    }
  }

  /** @param type text, number or secret */
  record Slot(String type, @JsonProperty("default") JsonNode preset) {}

  /** An entry with everything around it applied. */
  private record Resolved(String blueprint, String contract, Map<String, Slot> slots, Map<String, JsonNode> values,
      Map<String, String> fixedBy, List<String> problems) {}

  private static final Set<String> TYPES = Set.of("text", "number", "secret");

  private final Map<String, Offer> offers = new TreeMap<>();
  private final Map<String, Entry> entries = new LinkedHashMap<>();
  private final Map<String, BiFunction<String, Map<String, String>, Aspect>> blueprints = new HashMap<>();
  private Function<String, String> secrets = System::getenv;
  private Path file;

  /** Reads a catalogue file. Its blueprints still need their code, see {@link #blueprint}. */
  public static Catalogue read(Path file) throws IOException {
    Catalogue catalogue = new Catalogue();
    catalogue.file = file;
    try {
      catalogue.entries.putAll(YAML.readValue(Files.readString(file), new TypeReference<LinkedHashMap<String, Entry>>() {}));
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalArgumentException(file + ":\n- " + e.getOriginalMessage());
    }
    List<String> problems = new ArrayList<>();
    catalogue.entries.forEach((name, entry) -> {
      if ((entry.offers() == null) == (entry.use() == null)) {
        problems.add(name + ": an entry is a blueprint with offers, or it wraps another entry with use");
      } else if (entry.use() == null && !Description.CONTRACTS.contains(entry.offers())) {
        problems.add(name + ": '" + entry.offers() + "' is no contract of an open place, known are " + Description.CONTRACTS);
      } else if (entry.use() != null && !catalogue.entries.containsKey(entry.use())) {
        problems.add(name + ": there is no entry '" + entry.use() + "' to use");
      } else if (entry.use() != null && !entry.slots().isEmpty()) {
        problems.add(name + ": only a blueprint has slots");
      }
      entry.slots().forEach((slot, declared) -> {
        if (declared.type() == null || !TYPES.contains(declared.type())) {
          problems.add(name + ": slot '" + slot + "' needs a type, one of " + new TreeSet<>(TYPES));
        }
      });
    });
    if (!problems.isEmpty()) throw new IllegalArgumentException(file + ":\n- " + String.join("\n- ", problems));
    return catalogue;
  }

  /**
   * Offers something under a name.
   *
   * @param contract the contract it keeps: {@link Description#HTTP}, {@link Description#BROKER}, {@link Description#STORE}
   *     or {@link Description#SIGN_IN}
   * @param aspect gives the aspect for one part. A store is asked once for every part, so each can keep its own.
   *     A sign-in is asked once for the whole application, with ""
   */
  public Catalogue offer(String name, String contract, Function<String, Aspect> aspect) {
    if (!Description.CONTRACTS.contains(contract)) {
      throw new IllegalArgumentException("'" + contract + "' is no contract of an open place, known are " + Description.CONTRACTS);
    }
    offers.put(name, new Offer(contract, aspect));
    return this;
  }

  /**
   * Gives a blueprint of the catalogue file its code.
   *
   * @param aspect gets the name of the part and the settings by name, a secret already looked up. In a text,
   *     {part} stands for the name of the part, so that every part can have a place of its own
   */
  public Catalogue blueprint(String name, BiFunction<String, Map<String, String>, Aspect> aspect) {
    blueprints.put(name, aspect);
    return this;
  }

  /** Where a secret comes from, by the name the catalogue gives it. Without this it is the environment. */
  public Catalogue secrets(Function<String, String> secrets) {
    this.secrets = secrets;
    return this;
  }

  /**
   * What the catalogue has for a contract: every name, and what is still missing before it can be chosen.
   * Nothing is missing for an offer that can be chosen as it is. A blocked entry is not among them.
   */
  public Map<String, List<String>> offering(String contract) {
    Map<String, List<String>> offering = new TreeMap<>();
    for (String name : names()) {
      if (entries.containsKey(name) && entries.get(name).blocked() != null) continue;
      List<String> missing = new ArrayList<>();
      Offer offer = find(name, missing);
      if (offer != null && contract.equals(offer.contract())) {
        String prefix = "catalogue " + (file == null ? "" : file.getFileName()) + ": " + name + ": ";
        offering.put(name, missing.stream().map(problem -> problem.startsWith(prefix) ? problem.substring(prefix.length()) : problem).toList());
      }
    }
    return offering;
  }

  /** Every name a weave file can choose. */
  Set<String> names() {
    Set<String> names = new TreeSet<>(offers.keySet());
    names.addAll(entries.keySet());
    return names;
  }

  /**
   * The offer of this name, or null. Null with a problem if the entry is there and cannot be used as it is.
   *
   * @param problems receives why an entry cannot be used
   */
  Offer find(String name, List<String> problems) {
    if (offers.containsKey(name)) return offers.get(name);
    if (!entries.containsKey(name)) return null;
    Resolved resolved = resolve(name, new ArrayList<>());
    List<String> found = new ArrayList<>(resolved.problems());
    Set<String> open = new TreeSet<>(resolved.slots().keySet());
    open.removeAll(resolved.values().keySet());
    if (!open.isEmpty()) found.add("still open: " + String.join(", ", open));
    var code = blueprints.get(resolved.blueprint());
    if (code == null) found.add("the blueprint '" + resolved.blueprint() + "' has no code, give it with blueprint");
    if (!found.isEmpty()) {
      found.forEach(problem -> problems.add("catalogue " + file.getFileName() + ": " + name + ": " + problem));
      return new Offer(resolved.contract(), null);
    }
    return new Offer(resolved.contract(), part -> {
      Map<String, String> settings = new TreeMap<>();
      resolved.values().forEach((slot, value) -> settings.put(slot, value.has("secret")
          ? secret(name, slot, value.get("secret").asText()) : value.asText().replace("{part}", part)));
      return code.apply(part, settings);
    });
  }

  private String secret(String entry, String slot, String name) {
    String secret = secrets.apply(name);
    if (secret == null) {
      throw new IllegalArgumentException("catalogue " + file.getFileName() + ": " + entry + ": the secret '" + name + "' for " + slot + " is not there");
    }
    return secret;
  }

  private Resolved resolve(String name, List<String> around) {
    Entry entry = entries.get(name);
    if (entry.use() == null) {
      Map<String, JsonNode> values = new TreeMap<>();
      entry.slots().forEach((slot, declared) -> {
        if (declared.preset() != null) values.put(slot, declared.preset());
      });
      return new Resolved(name, entry.offers(), entry.slots(), values, new HashMap<>(), new ArrayList<>());
    }
    if (around.contains(name)) {
      return new Resolved(name, null, Map.of(), new TreeMap<>(), new HashMap<>(), new ArrayList<>(List.of("it uses itself")));
    }
    around.add(name);
    Resolved inside = resolve(entry.use(), around);
    String blocked = entries.get(entry.use()).blocked();
    if (blocked != null) inside.problems().add("'" + entry.use() + "' is blocked: " + blocked);
    give(name, "fixed", entry.fixed(), inside);
    give(name, "default", entry.defaults(), inside);
    give(name, "set", entry.set(), inside);
    entry.fixed().keySet().forEach(slot -> inside.fixedBy().putIfAbsent(slot, name));
    return inside;
  }

  private static void give(String name, String how, Map<String, JsonNode> given, Resolved inside) {
    given.forEach((slot, value) -> {
      Slot declared = inside.slots().get(slot);
      if (declared == null) {
        inside.problems().add(how + ": there is no slot '" + slot + "', known are " + new TreeSet<>(inside.slots().keySet()));
      } else if (inside.fixedBy().containsKey(slot)) {
        inside.problems().add(how + ": '" + slot + "' is fixed by " + inside.fixedBy().get(slot));
      } else if (declared.type().equals("secret") && !(value.isObject() && value.hasNonNull("secret") && value.size() == 1)) {
        inside.problems().add(how + ": '" + slot + "' is a secret, so name where it comes from with { secret: NAME }");
      } else if (declared.type().equals("number") && !value.isNumber()) {
        inside.problems().add(how + ": '" + slot + "' takes a number");
      } else if (declared.type().equals("text") && !value.isTextual()) {
        inside.problems().add(how + ": '" + slot + "' takes a text");
      } else {
        inside.values().put(slot, value);
      }
    });
  }
}
