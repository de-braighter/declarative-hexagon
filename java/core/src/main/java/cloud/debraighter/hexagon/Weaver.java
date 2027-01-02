package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Weaves the declarations and the registered code into running parts. Every mistake in the files is
 * reported here, before the first request.
 */
public final class Weaver {
  /**
   * One resource, ready to serve calls.
   *
   * @param adapter the driving adapter, or null if the resource lives on messages only
   * @param useCases for a driving adapter of your own
   * @param documents the forms beside JSON in which the outside may ask for one item
   * @param store what keeps the changes of several items together, or null where the contract does not ask for it
   */
  public record Woven(Resource resource, Part adapter, Part useCases, List<DocumentForm> documents, Together.Store store) {
    /** A resource that answers its items as JSON alone. */
    public Woven(Resource resource, Part adapter, Part useCases) {
      this(resource, adapter, useCases, List.of(), null);
    }
  }

  /**
   * Everything a server needs.
   *
   * @param resources the woven resources by path
   * @param files the files beside them by path, see {@link Pages}. Only the whole application has some
   * @param signIn who knows the person behind a request, for the parts too, or null if the application has nobody
   *     who does. A part has none of its own
   * @param parts the applications this one is made of, by the path under which each of them is reached
   * @param hidden the calls that exist inside and are not offered to the outside, such as GET /library/members
   * @param storages what the application and its parts hold until it ends
   * @param doors the other ways into the application, beside HTTP and its pages
   * @param dueRounds what does the actions that are due by themselves, or null
   */
  public record Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn, Map<String, Application> parts,
      Set<String> hidden, List<Storage> storages, List<Door> doors, DueRounds dueRounds) implements AutoCloseable {
    /** An application in which nothing is due by itself. */
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn, Map<String, Application> parts,
        Set<String> hidden, List<Storage> storages, List<Door> doors) {
      this(resources, files, signIn, parts, hidden, storages, doors, null);
    }

    /** An application without a sign-in. */
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files) {
      this(resources, files, null);
    }

    /** An application without another door. */
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn, Map<String, Application> parts,
        Set<String> hidden, List<Storage> storages) {
      this(resources, files, signIn, parts, hidden, storages, List.of());
    }

    /** An application that is not made of others. */
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn) {
      this(resources, files, signIn, Map.of(), Set.of(), List.of());
    }

    /** The resource that the outside reaches at this path, also inside a part, or null. */
    public Woven at(String path) {
      Woven own = resources.get(path);
      if (own != null) return own;
      return parts.entrySet().stream().filter(part -> path.startsWith(part.getKey() + "/")).findFirst()
          .map(part -> part.getValue().at(path.substring(part.getKey().length()))).orElse(null);
    }

    @Override
    public void close() {
      stopDueActions();
      storages.forEach(Storage::close);
    }

    /** Begins no more actions that are due by themselves. Calls from outside go on. */
    public void stopDueActions() {
      if (dueRounds != null) dueRounds.close();
    }
  }

  /** A weave file and the files it is made of, read and not yet built. */
  /** @param open whether this is the contract of a part that is asked for and that nobody has chosen yet */
  private record Read(Path file, String name, Declarations declarations, Map<String, Read> parts, boolean open) {}

  private final Registry registry;
  private final Declarations declarations;
  private final List<String> problems;

  private Weaver(Registry registry, Declarations declarations) {
    this.registry = registry;
    this.declarations = declarations;
    this.problems = new ArrayList<>(declarations.problems());
  }

  /**
   * The addresses of hidden messages on the way, by the address in the contract. A hidden message travels
   * under a name of the application's own, so nobody outside hears it and nobody outside can send it.
   */
  private Map<String, String> inside = Map.of();

  private Map<String, Channels.Channel> channels() {
    Map<String, Channels.Channel> channels = new HashMap<>();
    declarations.channels().forEach((address, channel) -> channels.put(inside.getOrDefault(address, address), channel));
    return channels;
  }

  /** The name under which the messages hidden by this file travel. */
  private static Map<String, String> inside(Read read, Map<String, String> around) {
    Map<String, String> inside = new HashMap<>(around);
    Path directory = read.file().getParent();
    String scope = directory == null || directory.getFileName() == null ? "application" : directory.getFileName().toString();
    read.declarations().hide().stream().filter(entry -> !entry.startsWith("/") && !entry.contains(" "))
        .forEach(address -> inside.put(address, scope + ".inside." + address));
    return inside;
  }

  /**
   * A checked resource and what its parts are built with. A factory is null if nothing needs its part.
   */
  private record Checked(Resource resource, BiFunction<Resource, Part, Part> driving,
      BiFunction<Resource, Part, Part> useCase, Function<Resource, Part> driven) {}

  /** Returns the woven resources by path. Throws if the files contain any mistake. */
  public static Map<String, Woven> weave(Path weaveFile, Registry registry) throws IOException {
    return application(weaveFile, registry).resources();
  }

  /** Returns the woven resources and the files beside them. Throws if the files contain any mistake. */
  public static Application application(Path weaveFile, Registry registry) throws IOException {
    return application(weaveFile, part -> part.isEmpty() ? registry : null);
  }

  /**
   * The same for a weave file that is made of others. A part does not know that it is a part, so it brings
   * its own code and keeps its own store: every part has a registry of its own.
   *
   * @param registries gives the registry for the file itself, asked with "", and for each part, asked with
   *     its name, such as library, or lending.library for a part of a part
   */
  public static Application application(Path weaveFile, Function<String, Registry> registries) throws IOException {
    return application(weaveFile, null, registries);
  }

  /**
   * The same for a weave file that fills open places with set. The weave file chooses among the offers of
   * the catalogue, and the registries bring only what is the application's own, such as its hooks.
   *
   * @param registries may give null for a part that has no code of its own
   */
  public static Application application(Path weaveFile, Catalogue catalogue, Function<String, Registry> registries)
      throws IOException {
    Read read = tree(weaveFile);
    List<String> problems = new ArrayList<>();
    claims(read, problems);
    raise(weaveFile, problems);
    // Every part is checked before the first one is built, so a mistake in one leaves no other half started.
    // First what the files say about themselves, so that a place set twice or misspelled is named as such.
    if (sound(read)) description(read);
    Function<String, Registry> once = filled(read, catalogue, registries);
    Map<String, Pages.File> files = checked(read, once);
    Description description = description(read);
    List<Storage> storages = new ArrayList<>();
    try {
      fits(read, once, files, signIn(once));
      prepare(read, once, storages, problems);
      raise(weaveFile, problems);
      storages.forEach(Storage::commit);
      Registry outermost = once.apply("");
      DueRounds dueRounds = new DueRounds(outermost == null ? Today.UTC : outermost.today);
      Application built = build(read, once, Map.of(), dueRounds);
      Application application = new Application(built.resources(), files, signIn(once), built.parts(), description.hidden(), storages, built.doors(), dueRounds);
      dueRounds.start();
      return application;
    } catch (RuntimeException e) {
      storages.forEach(Storage::close);
      throw e;
    }
  }

  /**
   * Finds the mistakes without building a part, so no store is touched and nobody receives a
   * message. Only what a part of the application's own refuses in its constructor stays unseen,
   * whether its use cases for actions ask the rules, and
   * whether there is a sign-in, because that belongs to the place where the application runs.
   * Throws if the files contain any mistake.
   */
  public static void check(Path weaveFile, Registry registry) throws IOException {
    check(weaveFile, part -> part.isEmpty() ? registry : null);
  }

  /** The same for a weave file that is made of others, see {@link #application(Path, Function)}. */
  public static void check(Path weaveFile, Function<String, Registry> registries) throws IOException {
    check(weaveFile, null, registries);
  }

  /** The same for a weave file that fills open places with set, see {@link #application(Path, Catalogue, Function)}. */
  public static void check(Path weaveFile, Catalogue catalogue, Function<String, Registry> registries) throws IOException {
    Read read = tree(weaveFile);
    List<String> problems = new ArrayList<>();
    claims(read, problems);
    raise(weaveFile, problems);
    if (sound(read)) description(read);
    checked(read, filled(read, catalogue, registries));
  }

  /** Whether the files could be read without a mistake. Otherwise the check of every part says more. */
  private static boolean sound(Read read) {
    return read.declarations().problems().isEmpty() && read.parts().values().stream().allMatch(Weaver::sound);
  }

  /**
   * The registries with what the weave files set. Every part is asked once, so a part has one registry
   * however often it is looked at.
   */
  private static Function<String, Registry> filled(Read read, Catalogue catalogue, Function<String, Registry> registries) {
    Map<String, List<Aspect>> chosen = new HashMap<>();
    List<String> problems = new ArrayList<>();
    choose(read, Map.of(), catalogue, chosen, problems);
    chooseSignIn(read, catalogue, chosen, problems);
    raise(read.file(), problems);
    Map<String, Registry> asked = new HashMap<>();
    return part -> asked.computeIfAbsent(part, name -> {
      Registry registry = registries.apply(name);
      List<Aspect> aspects = chosen.getOrDefault(name, List.of());
      if (registry == null && !aspects.isEmpty()) registry = new Registry();
      for (Aspect aspect : aspects) registry.with(aspect);
      return registry;
    });
  }

  /**
   * Finds for every file what fills its places: what the file sets itself, or else what a file around it sets.
   *
   * @param around what the files around this one set, by the place as this file names it
   */
  private static void choose(Read read, Map<String, String> around, Catalogue catalogue, Map<String, List<Aspect>> chosen,
      List<String> problems) {
    Map<String, String> set = read.declarations().set();
    String where = read.name().isEmpty() ? "" : "in part " + read.name() + ": ";
    if (catalogue == null && set.keySet().stream().anyMatch(place -> Description.CONTRACTS.contains(Description.contract(place)))) {
      problems.add(where + "set needs a catalogue to choose from, so start with application(weaveFile, catalogue, registries)");
      return;
    }
    set.forEach((place, name) -> {
      if (!Description.CONTRACTS.contains(Description.contract(place))) return;
      List<String> found = new ArrayList<>();
      Catalogue.Offer offer = catalogue.find(name, found);
      found.forEach(problem -> problems.add(where + "set: " + place + ": " + problem));
      String contract = Description.contract(place);
      if (offer == null) {
        problems.add(where + "set: the catalogue has no '" + name + "' for " + place + ", known are " + catalogue.names());
      } else if (offer.contract() != null && !offer.contract().equals(contract)) {
        problems.add(where + "set: " + place + " takes a " + contract + ", and '" + name + "' is a " + offer.contract());
      }
    });
    Map<String, String> here = new HashMap<>(around);
    here.putAll(set);
    if (!read.declarations().resources().isEmpty()) {
      for (String contract : Description.CONTRACTS) {
        if (contract.equals(Description.SIGN_IN)) continue;
        Catalogue.Offer offer = here.containsKey(contract) ? catalogue.find(here.get(contract), new ArrayList<>()) : null;
        if (offer != null && offer.aspect() != null && contract.equals(offer.contract())) {
          chosen.computeIfAbsent(read.name(), name -> new ArrayList<>()).add(offer.aspect().apply(read.name()));
        }
      }
    }
    read.parts().forEach((name, part) -> choose(part, inside(name, here), catalogue, chosen, problems));
  }

  /** The sign-in belongs to the whole application, whichever of its files chooses it, so all files have to choose the same. */
  private static void chooseSignIn(Read read, Catalogue catalogue, Map<String, List<Aspect>> chosen, List<String> problems) {
    Set<String> names = new TreeSet<>();
    signInsSet(read, names);
    if (names.size() > 1) {
      problems.add("set: the whole application has one signIn, and its files choose several: " + names);
    } else if (names.size() == 1 && catalogue != null) {
      Catalogue.Offer offer = catalogue.find(names.iterator().next(), new ArrayList<>());
      if (offer != null && offer.aspect() != null && Description.SIGN_IN.equals(offer.contract())) {
        chosen.computeIfAbsent("", name -> new ArrayList<>()).add(offer.aspect().apply(""));
      }
    }
  }

  private static void signInsSet(Read read, Set<String> names) {
    String name = read.declarations().set().get(Description.SIGN_IN);
    if (name != null) names.add(name);
    read.parts().values().forEach(part -> signInsSet(part, names));
  }

  /** What a file sets for the places of one of its parts, by the place as the part names it. */
  private static Map<String, String> inside(String part, Map<String, String> set) {
    Map<String, String> inside = new HashMap<>();
    set.forEach((place, offer) -> {
      if (Description.shared(place)) inside.put(place, offer);
      else if (place.startsWith(part + ".")) inside.put(place.substring(part.length() + 1), offer);
    });
    return inside;
  }

  /**
   * The names of the parts whose store the weave files set to the offer of this name, with "" for the file itself. So
   * whoever brings the registries knows which part needs no other store. Throws if a file cannot be read.
   */
  public static Set<String> storesSetTo(String offer, Path weaveFile) throws IOException {
    Set<String> parts = new TreeSet<>();
    storesSetTo(offer, tree(weaveFile), Map.of(), parts);
    return parts;
  }

  private static void storesSetTo(String offer, Read read, Map<String, String> around, Set<String> parts) {
    Map<String, String> here = new HashMap<>(around);
    here.putAll(read.declarations().set());
    if (offer.equals(here.get(Description.STORE))) parts.add(read.name());
    read.parts().forEach((name, part) -> storesSetTo(offer, part, inside(name, here), parts));
  }

  /** The weave file and those of its parts, by the name of the part, or "" for the file itself. Throws if one cannot be read. */
  public static Map<String, Path> weaveFiles(Path weaveFile) throws IOException {
    Map<String, Path> files = new LinkedHashMap<>();
    weaveFiles(tree(weaveFile), files);
    return files;
  }

  private static void weaveFiles(Read read, Map<String, Path> files) {
    files.put(read.name(), read.file());
    read.parts().values().forEach(part -> weaveFiles(part, files));
  }

  /**
   * What works today and goes away: the hooks at the store, by the file and its parts. A store only keeps items, so a
   * rule of the domain belongs into the use case. Throws if a file cannot be read.
   */
  public static List<String> deprecations(Path weaveFile) throws IOException {
    List<String> found = new ArrayList<>();
    deprecations(tree(weaveFile), found);
    return found;
  }

  private static void deprecations(Read read, List<String> found) {
    String where = read.name().isEmpty() ? "" : "in part " + read.name() + ": ";
    read.declarations().resources().values().forEach(resource -> resource.hookNames().keySet().stream().sorted()
        .filter(key -> Hook.Point.parse(key).filter(point -> point.layer() == Hook.Layer.DRIVEN).isPresent())
        .forEach(key -> found.add(where + resource.path() + ": hook " + key
            + " is deprecated, because a store only keeps items. Use a hook of the use case")));
    read.parts().values().forEach(part -> deprecations(part, found));
  }

  /**
   * What the application says about itself to the outside: the calls and messages it offers and the messages
   * it needs. It takes no registry, because the files say it all. Throws if the files contain any mistake.
   */
  public static Description describe(Path weaveFile) throws IOException {
    Read read = tree(weaveFile);
    List<String> problems = new ArrayList<>();
    claims(read, problems);
    raise(weaveFile, problems);
    return description(read);
  }

  private static Description description(Read read) {
    return description(read, List.of());
  }

  /** @param implementing the applications whose contract this one is, so that a circle of them is seen */
  private static Description description(Read read, List<Path> implementing) {
    raise(read.file(), read.declarations().problems());
    Map<String, Description> parts = new LinkedHashMap<>();
    read.parts().forEach((name, part) -> parts.put(name, description(part, implementing)));
    List<String> problems = new ArrayList<>();
    Description description = Description.of(read.declarations(), parts, problems);
    for (Path contract : read.declarations().keeps()) {
      Path target = contract.toAbsolutePath().normalize();
      if (!Files.isRegularFile(target)) {
        problems.add("implements: there is no weave file at " + target);
        continue;
      }
      List<Path> chain = new ArrayList<>(implementing);
      chain.add(read.file());
      if (chain.contains(target)) {
        problems.add("implements " + read.file().getParent().relativize(target) + ": leads back to itself");
        continue;
      }
      try {
        Deque<Path> around = new ArrayDeque<>();
        around.push(read.file());
        description.breaks(description(read(target, "", around), chain))
            .forEach(broken -> problems.add("implements " + read.file().getParent().relativize(target) + ": " + broken));
      } catch (IOException e) {
        problems.add("implements: " + target + " cannot be read");
      }
    }
    raise(read.file(), problems);
    return description;
  }

  /** A contract says what holds and has no inside, so neither it nor an application made of it can run. */
  private static void runnable(Read read) {
    if (read.open()) {
      raise(read.file(), List.of("part '" + read.name() + "' is still open: it asks for an application that keeps this contract."
          + " Choose one with set"));
    }
    if (read.declarations().contract()) {
      raise(read.file(), List.of((read.name().isEmpty() ? "this" : "part '" + read.name() + "'")
          + " is a contract: it says what holds and has no inside, so it cannot run. Run an application that implements it"));
    }
    read.parts().values().forEach(Weaver::runnable);
  }

  private static void check(Read read, Function<String, Registry> registries) {
    Weaver weaver = weaver(read, registries);
    if (weaver != null) {
      weaver.check();
      weaver.documents();
      weaver.checkStorages();
      if (!read.name().isEmpty() && weaver.registry.pages != null) weaver.problems.add(NO_PAGES);
      weaver.checkPages(pages(registries), read.name().isEmpty());
    }
    raise(read.file(), weaver == null ? read.declarations().problems() : weaver.problems);
    read.parts().values().forEach(part -> check(part, registries));
  }

  /**
   * Checks every file, and says with a mistake which places nobody has filled. Of a sign-in it says nothing, because
   * a check does not know the place where the application runs. Its start says that, see {@link #checkPersons}.
   *
   * @return the files of the pages of the whole application
   */
  private static Map<String, Pages.File> checked(Read read, Function<String, Registry> registries) {
    runnable(read);
    try {
      check(read, registries);
      return files(read, pages(registries));
    } catch (IllegalArgumentException e) {
      Set<String> open = new TreeSet<>();
      open(read, registries, open);
      if (open.isEmpty()) throw e;
      throw new IllegalArgumentException(e.getMessage() + "\nStill open: " + String.join(", ", open)
          + ". Somebody has to bring these before the application can run, see Weaver.describe.", e);
    }
  }

  /**
   * The places of {@link Description#open()} that the registries do not fill: no registry for the part, no
   * adapter of the name the weave file asks for, nobody who carries messages, or nobody who knows the persons.
   */
  public static Set<String> open(Path weaveFile, Function<String, Registry> registries) throws IOException {
    Read read = tree(weaveFile);
    Set<String> open = new TreeSet<>();
    open(read, registries, open);
    if (asksForPerson(read) && signIn(registries) == null) open.add(Description.SIGN_IN);
    return open;
  }

  private static boolean asksForPerson(Read read) {
    return read.declarations().resources().values().stream().anyMatch(Resource::asksForPerson)
        || read.parts().values().stream().anyMatch(Weaver::asksForPerson);
  }

  private static void open(Read read, Function<String, Registry> registries, Set<String> open) {
    Registry registry = registries.apply(read.name());
    for (Resource resource : read.declarations().resources().values()) {
      if (resource.http() && (registry == null || !registry.driving.containsKey(resource.delegates().driving()))) {
        open.add(Description.HTTP);
      }
      if ((!resource.receive().isEmpty() || !resource.send().isEmpty()) && (registry == null || registry.messaging == null)) {
        open.add(Description.BROKER);
      }
      if (registry == null || !registry.driven.containsKey(resource.delegates().driven())) {
        open.add(read.name().isEmpty() ? Description.STORE : read.name() + "." + Description.STORE);
      }
    }
    read.parts().values().forEach(part -> open(part, registries, open));
  }

  private static final String NO_PAGES = "the pages belong to the whole application and not to a part, so its registry must have none";

  /** Who draws the pages of the whole application, or null if it has none. */
  private static Pages pages(Function<String, Registry> registries) {
    Registry whole = registries.apply("");
    return whole == null ? null : whole.pages;
  }

  /** Who knows the persons of the whole application, or null if nobody does. */
  private static SignIn signIn(Function<String, Registry> registries) {
    Registry whole = registries.apply("");
    return whole == null ? null : whole.signIn;
  }

  /** The files of the pages of the whole application, once every file is right by itself. */
  private static Map<String, Pages.File> files(Read read, Pages pages) {
    if (pages == null) return Map.of();
    List<String> problems = new ArrayList<>();
    Map<String, Pages.File> files = pages.files(placed(read, ""), problems);
    underPages(files, beside(read)).forEach(problems::add);
    raise(read.file(), problems);
    return files;
  }

  /** The files that a page shows. One that only wraps a part has nothing to show, so the part stands for it. */
  private static List<Pages.Placed> placed(Read read, String place) {
    Declarations own = read.declarations();
    boolean wraps = read.parts().size() == 1 && own.ui() == null && own.resources().values().stream().noneMatch(Resource::http);
    List<Pages.Placed> placed = new ArrayList<>();
    if (!wraps) placed.add(new Pages.Placed(read.file(), read.name(), place, own));
    read.parts().forEach((name, part) -> {
      String at = own.parts().get(name).at();
      placed.addAll(placed(part, at == null ? place : place + at));
    });
    return placed;
  }

  /** The paths of the parts without a place of their own, which stand beside those of the file itself. */
  private static Set<String> beside(Read read) {
    Set<String> beside = new TreeSet<>();
    read.parts().forEach((name, part) -> {
      if (read.declarations().parts().get(name).at() != null) return;
      beside.addAll(paths(part.declarations()));
      beside.addAll(beside(part));
    });
    return beside;
  }

  private static List<String> paths(Declarations declarations) {
    return declarations.resources().values().stream().filter(Resource::http).map(Resource::path).toList();
  }

  /** A mistake for each of the paths that a file of the pages takes. */
  private static List<String> underPages(Map<String, Pages.File> files, Collection<String> paths) {
    return paths.stream().filter(path -> files.keySet().stream().anyMatch(file -> file.equals(path) || file.startsWith(path + "/")))
        .map(path -> path + ": the application serves its pages under this path").toList();
  }

  /** Reads a weave file with everything it is made of, and puts in the applications that set chooses. */
  private static Read tree(Path weaveFile) throws IOException {
    Read read = read(weaveFile, "", new ArrayDeque<>());
    choose(read);
    return read;
  }

  /**
   * Puts an application where a part is only asked for. The innermost file that sets it decides, and the
   * application has to keep the contract whether or not it says so with implements.
   */
  private static void choose(Read read) throws IOException {
    for (Read part : read.parts().values()) choose(part);
    List<String> problems = new ArrayList<>();
    for (var set : read.declarations().set().entrySet()) {
      String place = set.getKey();
      if (Description.CONTRACTS.contains(Description.contract(place))) continue;
      Read around = read;
      String[] names = place.split("\\.");
      for (int i = 0; i < names.length - 1 && around != null; i++) around = around.parts().get(names[i]);
      Read asked = around == null ? null : around.parts().get(names[names.length - 1]);
      // What is no open part is reported with the other places that do not exist.
      if (asked == null || !asked.open()) continue;
      Path target = read.file().resolveSibling(set.getValue()).toAbsolutePath().normalize();
      if (!Files.isRegularFile(target)) {
        problems.add("set: " + place + ": there is no weave file at " + target);
        continue;
      }
      Deque<Path> files = new ArrayDeque<>();
      files.push(read.file());
      Read chosen = read(target, asked.name(), files);
      choose(chosen);
      if (chosen.declarations().contract()) {
        problems.add("set: " + place + ": " + set.getValue() + " is a contract itself, and a contract cannot run");
        continue;
      }
      List<String> breaks = description(chosen).breaks(description(asked));
      breaks.forEach(broken -> problems.add("set: " + place + ": " + set.getValue() + " does not keep the contract: " + broken));
      if (breaks.isEmpty()) around.parts().put(names[names.length - 1], chosen);
    }
    raise(read.file(), problems);
  }

  /** Reads a weave file and, through it, the files it is made of. */
  private static Read read(Path weaveFile, String name, Deque<Path> around) throws IOException {
    Path file = weaveFile.toAbsolutePath().normalize();
    Declarations declarations = Declarations.read(weaveFile);
    List<String> problems = new ArrayList<>();
    Map<String, Read> parts = new LinkedHashMap<>();
    around.push(file);
    for (var part : declarations.parts().entrySet()) {
      Path target = part.getValue().weaveFile().toAbsolutePath().normalize();
      if (around.contains(target)) {
        problems.add("parts." + part.getKey() + ": the file would be a part of itself");
      } else if (!Files.isRegularFile(target)) {
        problems.add("parts." + part.getKey() + ": there is no weave file at " + target);
      } else {
        Read inside = read(target, name.isEmpty() ? part.getKey() : name + "." + part.getKey(), around);
        if (part.getValue().open() && !inside.declarations().contract()) {
          problems.add("parts." + part.getKey() + ": contract names " + target + ", which is no contract. Take it with use");
        }
        parts.put(part.getKey(), part.getValue().open()
            ? new Read(inside.file(), inside.name(), inside.declarations(), inside.parts(), true) : inside);
      }
    }
    around.pop();
    raise(weaveFile, problems);
    return new Read(file, name, declarations, parts, false);
  }

  /**
   * The paths a file claims: its resources, the places of its parts, and what a part without a place claims.
   * A request must have one answer, so nothing claimed by one may be the same as, or lie below, what another claims.
   */
  private static Map<String, String> claims(Read read, List<String> problems) {
    String where = read.name().isEmpty() ? "" : "in part " + read.name() + ": ";
    Map<String, String> claims = new TreeMap<>();
    BiConsumer<String, String> claim = (path, who) -> {
      claims.forEach((other, owner) -> {
        if (owner.equals(who)) return;
        if (other.equals(path)) {
          problems.add(where + path + ": " + owner + " and " + who + " both offer it, so give one of them a place of its own with at");
        } else if (other.startsWith(path + "/") || path.startsWith(other + "/")) {
          problems.add(where + path + " of " + who + " and " + other + " of " + owner + " would answer the same requests");
        }
      });
      claims.putIfAbsent(path, who);
    };
    read.declarations().resources().values().stream().filter(Resource::http)
        .forEach(resource -> claim.accept(resource.path(), "the file itself"));
    read.parts().forEach((name, part) -> {
      Map<String, String> inside = claims(part, problems);
      String at = read.declarations().parts().get(name).at();
      if (at != null) claim.accept(at, "part " + name);
      else inside.keySet().forEach(path -> claim.accept(path, "part " + name));
    });
    return claims;
  }

  /** The weaver of the file's own resources. Null if it has none and nobody gave it a registry. */
  private static Weaver weaver(Read read, Function<String, Registry> registries) {
    Registry registry = registries.apply(read.name());
    if (registry != null) return new Weaver(registry, read.declarations());
    if (!read.declarations().resources().isEmpty()) {
      raise(read.file(), List.of(read.name().isEmpty() ? "the application has no registry"
          : "part '" + read.name() + "' has no registry of its own. Every part keeps its own store, so give one"
              + " for this name with application(weaveFile, registries)"));
    }
    return null;
  }

  private static Application build(Read read, Function<String, Registry> registries, Map<String, String> around, DueRounds dueRounds) {
    Map<String, String> inside = inside(read, around);
    Weaver weaver = weaver(read, registries);
    if (weaver != null) {
      weaver.inside = inside;
      if (weaver.registry.messaging != null) weaver.registry.messaging.hide(Set.copyOf(inside.values()));
    }
    Application own = weaver == null ? new Application(Map.of(), Map.of()) : weaver.build(read.file(), dueRounds);
    List<String> problems = new ArrayList<>(weaver == null ? read.declarations().problems() : List.of());
    Map<String, Woven> resources = new TreeMap<>(own.resources());
    Map<String, Application> parts = new TreeMap<>();
    read.parts().forEach((name, partRead) -> {
      Application part = build(partRead, registries, inside, dueRounds);
      String at = read.declarations().parts().get(name).at();
      if (at == null) {
        resources.putAll(part.resources());
        parts.putAll(part.parts());
      } else {
        parts.put(at, part);
      }
    });
    raise(read.file(), problems);
    return new Application(resources, own.files(), own.signIn(), parts, Set.of(), List.of(), own.doors());
  }

  /**
   * What only the place where the application runs can get wrong. It is asked before any store changes.
   *
   * @param files the files of the pages of the whole application
   * @param signIn who knows the persons of the whole application, or null
   */
  private static void fits(Read read, Function<String, Registry> registries, Map<String, Pages.File> files, SignIn signIn) {
    Weaver weaver = weaver(read, registries);
    if (weaver != null) {
      weaver.checkPersons(signIn);
      if (read.name().isEmpty()) weaver.checkPaths(read, files);
      else weaver.checkPart();
      raise(read.file(), weaver.problems);
    }
    read.parts().values().forEach(part -> fits(part, registries, files, signIn));
  }

  /** What stands beside the whole application answers before a resource or a part does, so it needs paths of its own. */
  private void checkPaths(Read read, Map<String, Pages.File> files) {
    List<String> paths = new ArrayList<>(paths(declarations));
    paths.addAll(beside(read));
    registry.doors.forEach(door -> free(door.paths(), files, paths, "the path belongs to another door of the application"));
    if (registry.signIn != null) free(registry.signIn.paths(), files, paths, "the path belongs to the sign-in");
    Set<String> beside = new TreeSet<>(files.keySet());
    registry.doors.forEach(door -> beside.addAll(door.paths()));
    if (registry.signIn != null) beside.addAll(registry.signIn.paths());
    places(read).forEach(at -> beside.stream().filter(path -> path.equals(at) || path.startsWith(at + "/"))
        .forEach(path -> problems.add(at + ": the application serves " + path + " itself, so no part can have this place")));
  }

  /** A part does not know the outside, so it has nothing that speaks to it for the whole. */
  private void checkPart() {
    if (registry.signIn != null) problems.add("a sign-in belongs to the whole application and not to a part");
    if (!registry.doors.isEmpty()) problems.add("a door belongs to the whole application and not to a part");
  }

  /** Where the parts stand. The parts of a part without a place of its own stand beside it. */
  private static Set<String> places(Read read) {
    Set<String> places = new TreeSet<>();
    read.parts().forEach((name, part) -> {
      String at = read.declarations().parts().get(name).at();
      if (at == null) places.addAll(places(part));
      else places.add(at);
    });
    return places;
  }

  private Application build(Path weaveFile, DueRounds dueRounds) {
    List<Checked> checked = check();
    documents();
    raise(weaveFile, problems);
    Map<String, Woven> woven = new TreeMap<>();
    checked.forEach(resource -> {
      Woven result = build(resource, dueRounds);
      if (result != null) woven.put(resource.resource().path(), result);
    });
    raise(weaveFile, problems);
    return new Application(woven, Map.of(), null, Map.of(), Set.of(), List.of(), registry.doors);
  }

  private static void raise(Path weaveFile, List<String> problems) {
    if (!problems.isEmpty()) {
      throw new IllegalArgumentException(weaveFile + ":\n- " + String.join("\n- ", problems));
    }
  }

  /** An application that asks for a person must not start without anybody who knows one. */
  private void checkPersons(SignIn signIn) {
    for (Resource resource : declarations.resources().values()) {
      List<Operation<?, ?>> closed = resource.closed();
      if (signIn == null && !closed.isEmpty()) {
        problems.add(resource.path() + ": the contract asks for a person, but the application has no sign-in, see " + closed);
      }
    }
  }

  /** @param taken the paths of the resources that the outside reaches at the top */
  private void free(Set<String> paths, Map<String, Pages.File> files, List<String> taken, String otherwise) {
    for (String path : paths) {
      if (files.containsKey(path) || taken.stream().anyMatch(resource -> path.equals(resource) || path.startsWith(resource + "/"))) {
        problems.add(path + ": " + otherwise);
      }
    }
  }

  /** The resources whose items an adapter keeps, with what it keeps of them. */
  private List<Resource> storedBy(String driven) {
    return declarations.resources().values().stream()
        .filter(resource -> resource.groups() == null && resource.delegates().driven().equals(driven)).map(Resource::stored).toList();
  }

  private void checkStorages() {
    Path migrations = declarations.migrations();
    if (migrations != null && registry.storages.keySet().stream().allMatch(driven -> storedBy(driven).isEmpty())) {
      problems.add("migrations need a store that can run them");
    }
    // The names in a migration can be judged only if the contract is right.
    if (!problems.isEmpty()) return;
    registry.storages.forEach((driven, storage) -> {
      if (!storedBy(driven).isEmpty()) problems.addAll(storage.check(migrations, storedBy(driven)));
    });
  }

  /**
   * Every part is prepared before the first one is changed, so all questions come at once.
   *
   * @param open receives the storages that the application now holds
   */
  private static void prepare(Read read, Function<String, Registry> registries, List<Storage> open, List<String> problems) {
    Weaver weaver = weaver(read, registries);
    if (weaver != null) {
      String where = read.name().isEmpty() ? "" : "in part " + read.name() + ": ";
      weaver.registry.storages.forEach((driven, storage) -> {
        if (weaver.storedBy(driven).isEmpty()) return;
        open.add(storage);
        storage.prepare(read.declarations().migrations(), weaver.storedBy(driven)).forEach(problem -> problems.add(where + problem));
      });
    }
    // Always in the same order, so that two starts do not wait for each other.
    new TreeMap<>(read.parts()).values().forEach(part -> prepare(part, registries, open, problems));
  }

  private List<Checked> check() {
    return declarations.resources().values().stream().map(this::check).toList();
  }

  /** A document shows an item of the contract, so the declarations have to be right first. */
  private void documents() {
    if (declarations.documents() != null && registry.documents == null) problems.add("documents needs the documents aspect in the registry");
    if (registry.documents != null) registry.documents.check(declarations, problems);
  }

  /**
   * What this file says about its pages. They are made of the declarations, so these have to be right first.
   *
   * @param pages who draws the pages of the whole application, or null
   * @param outermost whether the resources stand at the top, where the pages do
   */
  private void checkPages(Pages pages, boolean outermost) {
    if (declarations.ui() != null && pages == null) problems.add("ui needs pages in the registry");
    if (pages == null || !problems.isEmpty()) return;
    Map<String, Pages.File> files = pages.files(declarations, problems);
    if (outermost) problems.addAll(underPages(files, paths(declarations)));
  }

  private Checked check(Resource declared) {
    String path = declared.path();
    Resource.Delegates names = declared.delegates();
    boolean ownUseCases = !names.usecase().equals(Registry.CRUD);
    boolean hasActions = !declared.actions().isEmpty();
    boolean hasCrud = declared.operations().stream().anyMatch(operation -> !operation.action);

    // Only what the resource uses has to be there. So every aspect also works without the others.
    var driving = declared.http() ? find(path, "driving adapter", registry.driving, names.driving()) : null;
    var useCase = ownUseCases || hasCrud ? find(path, "use case", registry.useCases, names.usecase()) : null;
    var driven = ownUseCases && names.driven().equals(Registry.SQL)
        ? registry.driven.get(Registry.SQL) : find(path, "driven adapter", registry.driven, names.driven());
    if (hasActions && !ownUseCases && registry.actions == null) {
      problems.add(path + ": actions need use cases for actions in the registry");
    }
    if ((!declared.receive().isEmpty() || !declared.send().isEmpty()) && registry.messaging == null) {
      problems.add(path + ": receive and send need messages in the registry");
    }
    // The flow before, apply, after is the same in every part, so hooks work on replaced parts too.
    Map<Hook.Point, Hook<?, ?>> hooks = hooks(declared);
    String query = declared.hookNames().get(Hook.Point.QUERY);
    QueryHook queryHook = query == null ? null : find(path, "query hook", registry.queryHooks, query);
    if (driven != null) {
      registry.drivenChecks.getOrDefault(names.driven(), resource -> List.of()).apply(declared)
          .forEach(problem -> problems.add(path + ": " + problem));
    }
    return new Checked(declared.woven(hooks, queryHook), driving, useCase, driven);
  }

  /** The forms beside JSON: the content of a file, or the documents of an item. */
  private List<DocumentForm> forms(Resource resource, Part store) {
    if (resource.files() != null && store instanceof ItemFiles.Contents contents) return resource.files().forms(resource.documentTypes(), contents);
    return registry.documents == null ? List.of() : registry.documents.forms(resource.path());
  }

  private Woven build(Checked checked, DueRounds dueRounds) {
    Resource resource = checked.resource();
    Map<Hook.Point, Hook<?, ?>> hooks = resource.hooks();
    boolean ownUseCases = !resource.delegates().usecase().equals(Registry.CRUD);
    try {
      if (!resource.send().isEmpty()) {
        // An event is a step after the use case: by then the change is stored.
        Hook<Object, ObjectNode> send = registry.messaging.send(resource.on(inside), channels(), resource.on(inside).send());
        resource.send().keySet().forEach(operation -> hooks.merge(
            new Hook.Point(Hook.Layer.USECASE, Hook.Phase.AFTER, operation), send, Weaver::both));
        // A message that would break its channel is refused before the store writes, so the answer stays true.
        Hook<Object, ObjectNode> check = registry.messaging.check(resource.on(inside), channels(), resource.on(inside).send());
        resource.send().keySet().forEach(operation -> hooks.merge(
            new Hook.Point(Hook.Layer.USECASE, Hook.Phase.BEFORE, operation), check, Weaver::both));
      }
      Part store = checked.driven() == null ? null : checked.driven().apply(resource);
      Part actions = ownUseCases || resource.actions().isEmpty() ? null : registry.actions.apply(resource, store);
      if (resource.hasRulesOnActions() && !(actions instanceof RulesOnActions)) {
        throw new IllegalArgumentException("the use cases for actions in the registry do not ask rules");
      }
      Part useCases = ownUseCases || resource.actions().isEmpty() ? checked.useCase().apply(resource, store)
          : checked.useCase() != null ? new UseCases(resource, checked.useCase().apply(resource, store), actions)
          : actions;
      if (!resource.send().isEmpty()) useCases = registry.messaging.around(resource.on(inside), useCases);
      boolean together = !resource.togethers().isEmpty();
      if (together && !(store instanceof Together.Store)) {
        throw new IllegalArgumentException("the store cannot keep the changes of several items together");
      }
      if (!resource.receive().isEmpty()) {
        registry.messaging.receive(resource.on(inside), channels(), useCases);
      }
      dueRounds.add(resource, store, useCases);
      return new Woven(resource, checked.driving() == null ? null : checked.driving().apply(resource, useCases), useCases,
          forms(resource, store),
          together ? announcing((Together.Store) store) : null);
    } catch (IllegalArgumentException e) {
      problems.add(resource.path() + ": " + e.getMessage());
      return null;
    }
  }

  /** The store with messages that go out only once all changes are there. */
  private Together.Store announcing(Together.Store store) {
    if (registry.messaging == null) return store;
    return new Together.Store() {
      @Override
      public <T> T together(Supplier<T> work) {
        return registry.messaging.together(() -> store.together(work));
      }
    };
  }

  private Map<Hook.Point, Hook<?, ?>> hooks(Resource resource) {
    Map<Hook.Point, Hook<?, ?>> hooks = new HashMap<>();
    resource.hookNames().forEach((key, name) -> {
      Hook.Point point = Hook.Point.parse(key).orElse(null);
      if (point == null) return; // the query hook
      RuleBinding rule = resource.ruleBindings().get(name);
      if (rule != null) {
        if (registry.hooks.containsKey(name)) {
          problems.add(resource.path() + ": hook '" + name + "' has a rule binding and a registered hook");
        } else if (!point.operation().action) { // An action asks its rule itself, once the state allows it.
          Hook<ObjectNode, ObjectNode> check = call -> {
            if (rule.usesStored() && call.stored() == null) {
              throw new IllegalStateException("The stored facts needed by rule '" + rule.name() + "' were not supplied");
            }
            RuleBinding.Decision decision = rule.apply(call.input(), call.stored() == null ? null : call.stored().item(), call.answers());
            call.asked(decision.asked());
            if (rule.usesStored() || !decision.asked().isEmpty() || !resource.managedOutputs().isEmpty()) call.approve(rule, decision.outputs());
          };
          hooks.put(point, check);
        }
        return;
      }
      Registry.TypedHook typed = find(resource.path(), "hook", registry.hooks, name);
      Operation<?, ?> operation = point.operation();
      if (typed == null) return;
      if (typed.input().isAssignableFrom(operation.input) && typed.output().isAssignableFrom(operation.output)) {
        hooks.put(point, typed.hook());
      } else {
        problems.add(resource.path() + ": hook '" + name + "' does not fit " + key + ": it is written for "
            + typed.input().getSimpleName() + " -> " + typed.output().getSimpleName() + ", the operation is "
            + operation.input.getSimpleName() + " -> " + operation.output.getSimpleName());
      }
    });
    return hooks;
  }

  /** Two hooks at the same point run one after the other. */
  @SuppressWarnings("unchecked")
  private static Hook<?, ?> both(Hook<?, ?> first, Hook<?, ?> second) {
    return call -> {
      ((Hook<Object, Object>) first).apply((Call<Object, Object>) (Call<?, ?>) call);
      ((Hook<Object, Object>) second).apply((Call<Object, Object>) (Call<?, ?>) call);
    };
  }

  private <T> T find(String path, String kind, Map<String, T> known, String name) {
    T found = known.get(name);
    if (found == null) {
      problems.add(path + ": " + kind + " '" + name + "' is not registered, known are "
          + new TreeSet<>(known.keySet()));
    }
    return found;
  }
}
