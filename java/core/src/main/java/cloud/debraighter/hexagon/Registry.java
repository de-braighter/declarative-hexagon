package cloud.debraighter.hexagon;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** Gives names to code, so that the weave file can refer to it without knowing any class. */
public class Registry {
  /** The names of the default delegates. The weave file means them when it names nothing else. */
  public static final String REST = "rest";
  public static final String CRUD = "crud";
  public static final String SQL = "sql";

  final Map<String, BiFunction<Resource, Part, Part>> driving = new HashMap<>();
  final Map<String, BiFunction<Resource, Part, Part>> useCases = new HashMap<>();
  final Map<String, Function<Resource, Part>> driven = new HashMap<>();
  final Map<String, Function<Resource, List<String>>> drivenChecks = new HashMap<>();
  final Map<String, Storage> storages = new HashMap<>();
  /** A hook together with the types it was written for. */
  record TypedHook(Class<?> input, Class<?> output, Hook<?, ?> hook) {}

  final Map<String, TypedHook> hooks = new HashMap<>();
  final Map<String, QueryHook> queryHooks = new HashMap<>();
  BiFunction<Resource, Part, Part> actions;
  Messaging messaging;
  Pages pages;
  DocumentCheck documents;
  SignIn signIn;
  Supplier<LocalDate> today = Today.UTC;
  final List<Door> doors = new ArrayList<>();

  public Registry(Aspect... aspects) {
    for (Aspect aspect : aspects) with(aspect);
  }

  /** What is registered later replaces what has the same name. */
  public final Registry with(Aspect aspect) {
    aspect.register(this);
    return this;
  }

  /** The factory gets the resource and the next part. */
  public Registry driving(String name, BiFunction<Resource, Part, Part> factory) {
    driving.put(name, factory);
    return this;
  }

  public Registry useCase(String name, BiFunction<Resource, Part, Part> factory) {
    useCases.put(name, factory);
    return this;
  }

  public Registry driven(String name, Function<Resource, Part> factory) {
    return driven(name, factory, resource -> resource.versioning().answered()
        ? List.of("an ETag needs a driven adapter that keeps revisions, and '" + name + "' does not say that it does") : List.of());
  }

  /** The check returns what the part cannot serve. It runs before any part is built. */
  public Registry driven(String name, Function<Resource, Part> factory, Function<Resource, List<String>> check) {
    driven.put(name, factory);
    drivenChecks.put(name, check);
    storages.remove(name); // it belonged to the part that had this name before
    return this;
  }

  /** What the driven parts with this name need once for all of them. */
  public Registry storage(String driven, Storage storage) {
    storages.put(driven, storage);
    return this;
  }

  /**
   * The use cases for the actions of a contract, unless a resource names use cases of its own. They
   * are separate from the ones named crud, so replacing those does not replace these.
   */
  public Registry actions(BiFunction<Resource, Part, Part> factory) {
    actions = factory;
    return this;
  }

  /** Needed as soon as the weave file uses receive or send. */
  public Registry messages(Messaging messaging) {
    this.messaging = messaging;
    return this;
  }

  /** Needed as soon as an operation of the contract asks for a person. */
  public Registry signIn(SignIn signIn) {
    this.signIn = signIn;
    return this;
  }

  /** Who reads the documents that the weave file names. Without it the application declares none. */
  public Registry documents(DocumentCheck documents) {
    this.documents = documents;
    return this;
  }

  /** One more way into the application, beside the ones that it has. */
  public Registry door(Door door) {
    doors.add(door);
    return this;
  }

  /** The day by which an action is due, of the whole application. Without it the day of UTC counts. */
  public Registry today(Supplier<LocalDate> today) {
    this.today = today;
    return this;
  }

  /** Files beside the resources. Without them the application has none. */
  public Registry pages(Pages pages) {
    this.pages = pages;
    return this;
  }

  /** The types say which operations the hook fits. The weaver checks that at start. */
  public <I, O> Registry hook(String name, Class<I> input, Class<O> output, Hook<I, O> hook) {
    hooks.put(name, new TypedHook(input, output, hook));
    return this;
  }

  public Registry queryHook(String name, QueryHook hook) {
    queryHooks.put(name, hook);
    return this;
  }
}
