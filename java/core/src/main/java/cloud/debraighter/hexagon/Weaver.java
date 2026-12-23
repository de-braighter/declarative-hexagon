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

  private final Registry registry;
  private final Declarations declarations;
  private final List<String> problems;

  private Weaver(Registry registry, Declarations declarations) {
    this.registry = registry;
    this.declarations = declarations;
    this.problems = new ArrayList<>(declarations.problems());
  }

  /** Returns the woven resources by path. Throws if the files contain any mistake. */
  public static Map<String, Woven> weave(Path weaveFile, Registry registry) throws IOException {
    Weaver weaver = new Weaver(registry, Declarations.read(weaveFile));
    Map<String, Woven> woven = new TreeMap<>();
    weaver.declarations.resources().forEach((path, resource) -> {
      Woven result = weaver.weave(resource);
      if (result != null) woven.put(path, result);
    });
    if (!weaver.problems.isEmpty()) {
      throw new IllegalArgumentException(weaveFile + ":\n- " + String.join("\n- ", weaver.problems));
    }
    return woven;
  }

  private Woven weave(Resource declared) {
    int before = problems.size();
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
    if (problems.size() > before || !declarations.problems().isEmpty()) return null;

    Resource resource = declared.woven(hooks, queryHook);
    try {
      if (!resource.send().isEmpty()) {
        // An event is a step after the use case: by then the change is stored.
        Hook<Object, ObjectNode> send = registry.messaging.send(resource, declarations.channels(), resource.send());
        resource.send().keySet().forEach(operation -> hooks.merge(
            new Hook.Point(Hook.Layer.USECASE, Hook.Phase.AFTER, operation), send, Weaver::both));
      }
      Part store = driven == null ? null : driven.apply(resource);
      Part useCases = ownUseCases || !hasActions ? useCase.apply(resource, store)
          : hasCrud ? new UseCases(resource, useCase.apply(resource, store), registry.actions.apply(resource, store))
          : registry.actions.apply(resource, store);
      if (!resource.receive().isEmpty()) {
        registry.messaging.receive(resource, declarations.channels(), useCases);
      }
      return new Woven(resource, driving == null ? null : driving.apply(resource, useCases), useCases);
    } catch (IllegalArgumentException e) {
      problems.add(path + ": " + e.getMessage());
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
