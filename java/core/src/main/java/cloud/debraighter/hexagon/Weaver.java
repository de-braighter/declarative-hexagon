package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;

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
   */
  public record Woven(Resource resource, Part adapter, Part useCases) {}

  /**
   * Everything a server needs.
   *
   * @param resources the woven resources by path
   * @param files the files beside them by path, see {@link Pages}
   * @param signIn who knows the person behind a request, or null if the application has nobody who does
   * @param storages what the application holds until it ends
   */
  public record Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn, List<Storage> storages)
      implements AutoCloseable {
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files, SignIn signIn) {
      this(resources, files, signIn, List.of());
    }

    /** An application without a sign-in. */
    public Application(Map<String, Woven> resources, Map<String, Pages.File> files) {
      this(resources, files, null);
    }

    @Override
    public void close() {
      storages.forEach(Storage::close);
    }
  }

  private final Registry registry;
  private final Declarations declarations;
  private final List<String> problems;

  private Weaver(Registry registry, Declarations declarations) {
    this.registry = registry;
    this.declarations = declarations;
    this.problems = new ArrayList<>(declarations.problems());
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
    Weaver weaver = new Weaver(registry, Declarations.read(weaveFile));
    List<Checked> checked = weaver.check();
    Map<String, Pages.File> files = weaver.files();
    weaver.documents();
    weaver.checkSignIn(files);
    weaver.checkStorages();
    weaver.throwProblems(weaveFile);
    List<Storage> storages = new ArrayList<>();
    try {
      weaver.prepare(storages);
      weaver.throwProblems(weaveFile);
      Map<String, Woven> woven = new TreeMap<>();
      checked.forEach(resource -> {
        Woven result = weaver.build(resource);
        if (result != null) woven.put(resource.resource().path(), result);
      });
      weaver.throwProblems(weaveFile);
      return new Application(woven, files, registry.signIn, storages);
    } catch (RuntimeException e) {
      storages.forEach(Storage::close);
      throw e;
    }
  }

  /**
   * Finds the mistakes without building a part, so no store is touched and nobody receives a
   * message. Only what a part of the application's own refuses in its constructor stays unseen, and
   * whether there is a sign-in, because that belongs to the place where the application runs.
   * Throws if the files contain any mistake.
   */
  public static void check(Path weaveFile, Registry registry) throws IOException {
    Weaver weaver = new Weaver(registry, Declarations.read(weaveFile));
    weaver.check();
    weaver.files();
    weaver.documents();
    weaver.checkStorages();
    weaver.throwProblems(weaveFile);
  }

  /** An application that asks for a person must not start without anybody who knows one. */
  private void checkSignIn(Map<String, Pages.File> files) {
    for (Resource resource : declarations.resources().values()) {
      List<Operation<?, ?>> closed = resource.operations().stream().filter(o -> !resource.access(o).open()).toList();
      if (registry.signIn == null && !closed.isEmpty()) {
        problems.add(resource.path() + ": the contract asks for a person, but the application has no sign-in, see " + closed);
      }
    }
    if (registry.signIn == null) return;
    for (String path : registry.signIn.paths()) {
      if (files.containsKey(path) || declarations.resources().values().stream().filter(Resource::http)
          .anyMatch(resource -> path.equals(resource.path()) || path.startsWith(resource.path() + "/"))) {
        problems.add(path + ": the path belongs to the sign-in");
      }
    }
  }

  private List<Resource> storedBy(String driven) {
    return declarations.resources().values().stream()
        .filter(resource -> resource.delegates().driven().equals(driven)).toList();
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

  /** @param open receives the storages that the application now holds */
  private void prepare(List<Storage> open) {
    registry.storages.forEach((driven, storage) -> {
      if (storedBy(driven).isEmpty()) return;
      open.add(storage);
      problems.addAll(storage.prepare(declarations.migrations(), storedBy(driven)));
    });
  }

  private void throwProblems(Path weaveFile) {
    if (!problems.isEmpty()) {
      throw new IllegalArgumentException(weaveFile + ":\n- " + String.join("\n- ", problems));
    }
  }

  private List<Checked> check() {
    return declarations.resources().values().stream().map(this::check).toList();
  }

  /** A document shows an item of the contract, so the declarations have to be right first. */
  private void documents() {
    if (declarations.documents() != null && registry.documents == null) problems.add("documents needs the documents aspect in the registry");
    if (registry.documents != null) registry.documents.check(declarations, problems);
  }

  /** Pages are made of the declarations, so these have to be right first. */
  private Map<String, Pages.File> files() {
    if (declarations.ui() != null && registry.pages == null) problems.add("ui needs pages in the registry");
    if (registry.pages == null || !problems.isEmpty()) return Map.of();
    Map<String, Pages.File> files = registry.pages.files(declarations, problems);
    declarations.resources().values().stream().filter(Resource::http).map(Resource::path)
        .filter(path -> files.keySet().stream().anyMatch(file -> file.equals(path) || file.startsWith(path + "/")))
        .forEach(path -> problems.add(path + ": the application serves its pages under this path"));
    return files;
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

  private Woven build(Checked checked) {
    Resource resource = checked.resource();
    Map<Hook.Point, Hook<?, ?>> hooks = resource.hooks();
    boolean ownUseCases = !resource.delegates().usecase().equals(Registry.CRUD);
    try {
      if (!resource.send().isEmpty()) {
        // An event is a step after the use case: by then the change is stored.
        Hook<Object, ObjectNode> send = registry.messaging.send(resource, declarations.channels(), resource.send());
        resource.send().keySet().forEach(operation -> hooks.merge(
            new Hook.Point(Hook.Layer.USECASE, Hook.Phase.AFTER, operation), send, Weaver::both));
      }
      Part store = checked.driven() == null ? null : checked.driven().apply(resource);
      Part useCases = ownUseCases || resource.actions().isEmpty() ? checked.useCase().apply(resource, store)
          : checked.useCase() != null ? new UseCases(resource, checked.useCase().apply(resource, store), registry.actions.apply(resource, store))
          : registry.actions.apply(resource, store);
      if (!resource.receive().isEmpty()) {
        registry.messaging.receive(resource, declarations.channels(), useCases);
      }
      return new Woven(resource, checked.driving() == null ? null : checked.driving().apply(resource, useCases), useCases);
    } catch (IllegalArgumentException e) {
      problems.add(resource.path() + ": " + e.getMessage());
      return null;
    }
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
        } else {
          Hook<ObjectNode, ObjectNode> check = call -> {
            if (rule.usesStored() && call.stored() == null) {
              throw new IllegalStateException("The stored facts needed by rule '" + rule.name() + "' were not supplied");
            }
            ObjectNode result = rule.apply(call.input(), call.stored() == null ? null : call.stored().item());
            if (rule.usesStored() || !resource.managedOutputs().isEmpty()) call.approve(rule, result);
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
