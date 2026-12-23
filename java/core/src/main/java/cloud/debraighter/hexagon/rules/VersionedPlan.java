package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.Kernel.Kind.*;
import static cloud.debraighter.hexagon.rules.RuleYaml.require;

import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A checked selector and the immutable predicate versions it may invoke. */
public final class VersionedPlan {
  private final Plan selector;
  private final Map<String, Plan> versions;
  private final Map<String, Type> inputs;
  private final Type returns;
  private final String release;
  private final Map<String, String> documents;

  VersionedPlan(Plan selector, Map<String, Plan> versions, String release, Map<String, String> documents) {
    this.selector = selector;
    this.versions = Collections.unmodifiableMap(new LinkedHashMap<>(versions));
    this.release = release;
    this.documents = Collections.unmodifiableMap(new LinkedHashMap<>(documents));
    Map<String, Type> proposal = versions.values().iterator().next().inputs();
    Map<String, Type> all = new LinkedHashMap<>(selector.inputs());
    versions.forEach((name, candidate) ->
        require(candidate.inputs().equals(proposal), "incompatible predicate input contracts for '" + name + "'"));
    proposal.forEach((name, type) -> {
      require(!all.containsKey(name) || all.get(name).equals(type), "incompatible selector input '" + name + "'");
      all.put(name, type);
    });
    inputs = Collections.unmodifiableMap(all);
    Map<String, Type> fields = new LinkedHashMap<>();
    fields.put("version", selector.returns());
    fields.put("allowed", Type.scalar(BOOLEAN));
    fields.put("release", Type.scalar(STRING));
    fields.put("facts", object(inputs));
    returns = object(fields);
  }

  private static Type object(Map<String, Type> fields) {
    return new Type(OBJECT, false, fields, fields.keySet(), null, List.of(),
        null, null, null, null, false, false);
  }

  public String name() {
    return selector.name();
  }

  public Plan selector() {
    return selector;
  }

  public Map<String, Plan> versions() {
    return versions;
  }

  public Map<String, Type> inputs() {
    return inputs;
  }

  public Type returns() {
    return returns;
  }

  public String release() {
    return release;
  }

  public Map<String, String> documents() {
    return documents;
  }

  public Map<String, Object> run(Map<String, ?> facts) {
    Map<String, Object> checked = Kernel.bind(inputs, facts);
    String version = (String) selector.run(arguments(selector, checked));
    Plan selected = versions.get(version);
    require(selected != null, "unknown selected rule version '" + version + "'");
    boolean allowed = Kernel.bool(selected.run(arguments(selected, checked)));
    Map<String, Object> result = Kernel.record("version", version, "allowed", allowed,
        "release", release, "facts", checked);
    returns.validate(result);
    return result;
  }

  private static Map<String, Object> arguments(Plan plan, Map<String, Object> facts) {
    Map<String, Object> selected = new LinkedHashMap<>();
    plan.inputs().keySet().forEach(name -> selected.put(name, facts.get(name)));
    return selected;
  }
}
