package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.RuleComposition;
import cloud.debraighter.hexagon.rules.RuleOutput;
import cloud.debraighter.hexagon.rules.VersionedPlan;
import cloud.debraighter.hexagon.rules.JsonLogicProvider;
import cloud.debraighter.hexagon.rules.DecisionArchive;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Checked inputs, verdict and managed outputs shared by the weaver and code generator. */
public record RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
    VersionedPlan versioned, String allow, Map<String, RuleOutput> outputs, Path archive, Refusal refusal) {
  public enum Kind { PROPOSED, STORED, INPUT, CONTEXT, JSON_LOGIC, ASKED, FIRST }

  /**
   * What a person hears when the rule says no.
   *
   * @param property the property or the input that it is about, or null if it is about none
   */
  public record Refusal(String property, String message) {}

  /**
   * What a rule can look at.
   *
   * @param proposal the item as it should become, or null before an action
   * @param stored the item as it is, or null
   * @param input what the caller gives to an action, or null
   * @param others what other items have answered, by the input that asks them
   */
  record Facts(ObjectNode proposal, ObjectNode stored, ObjectNode input, ObjectNode others) {
    Facts(ObjectNode proposal, ObjectNode stored, ObjectNode input) {
      this(proposal, stored, input, null);
    }
  }

  /** What a rule has decided: the values for the write, and what it was told of other items on the way. */
  record Decision(ObjectNode outputs, List<Question.Answered> asked) {}

  /**
   * A property of the proposal or stored item, which may be a list, or a fixed scalar fact from the weave file.
   *
   * @param value the fixed fact, or what stands in when the first of several sources finds nothing
   * @param arguments the sources that this one reads. For the first of several the names are their places, from 1 to 9
   * @param question what the source asks of other items, or null. Its arguments are the values that it compares with
   */
  public record Source(Kind kind, String property, Object value, JsonLogicProvider provider, Map<String, Source> arguments,
      RuleQuestion question) {
    public Source {
      arguments = Collections.unmodifiableMap(new TreeMap<>(arguments));
    }

    public Source(Kind kind, String property, Object value) {
      this(kind, property, value, null, Map.of(), null);
    }

    Source(RuleQuestion question) {
      this(Kind.ASKED, question.description(), null, null, question.arguments(), question);
    }

    /** The first of these sources that has a value, or the one that stands in for it. */
    static Source first(List<Source> sources, Object otherwise, String written) {
      Map<String, Source> places = new LinkedHashMap<>();
      sources.forEach(source -> places.put(String.valueOf(places.size() + 1), source));
      String description = "first(" + String.join(", ", sources.stream().map(Source::description).toList()) + ") else " + written;
      return new Source(Kind.FIRST, description, otherwise, null, places, null);
    }

    /** The value of a scalar source as JSON. */
    JsonNode node(Facts facts) {
      return outputNode(read(null, facts));
    }

    Object read(String argument, Facts facts) {
      return switch (kind) {
        case PROPOSED, STORED, INPUT, ASKED -> fact(found(argument, facts));
        case CONTEXT -> value;
        case FIRST -> arguments.values().stream().filter(source -> source.isThere(argument, facts)).findFirst()
            .map(source -> source.read(argument, facts)).orElse(value);
        case JSON_LOGIC -> {
          Map<String, Object> values = new LinkedHashMap<>();
          arguments.forEach((name, source) -> values.put(name, source.read(name, facts)));
          yield provider.run(values);
        }
      };
    }

    private JsonNode found(String argument, Facts facts) {
      ObjectNode holder = switch (kind) {
        case PROPOSED -> facts.proposal();
        case STORED -> facts.stored();
        case INPUT -> facts.input();
        case ASKED -> facts.others();
        default -> throw new IllegalStateException(kind + " reads no object");
      };
      return holder == null ? null : holder.get(kind == Kind.ASKED ? argument : property);
    }

    private boolean isThere(String argument, Facts facts) {
      JsonNode found = found(argument, facts);
      return found != null && !found.isNull();
    }

    /** What the source may ask of other items, or null. The first of several asks at most one. */
    RuleQuestion asking() {
      return kind != Kind.FIRST ? question
          : arguments.values().stream().map(Source::question).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** What the source asks in this call, or null. The first of several asks nothing once it has a value, or without a reference. */
    private RuleQuestion asking(Facts facts) {
      if (kind != Kind.FIRST) return question;
      for (Source source : arguments.values()) {
        if (source.question != null) return source.arguments.values().stream().allMatch(named -> named.isThere("", facts)) ? source.question : null;
        if (source.isThere("", facts)) return null;
      }
      return null;
    }

    boolean usesStored() {
      return kind == Kind.STORED || arguments.values().stream().anyMatch(Source::usesStored);
    }

    void properties(Kind of, Set<String> properties) {
      if (kind == of) properties.add(property);
      arguments.values().forEach(source -> source.properties(of, properties));
    }

    String description() {
      if (kind == Kind.ASKED || kind == Kind.FIRST) return property;
      if (kind != Kind.JSON_LOGIC) return kind.name().toLowerCase(java.util.Locale.ROOT) + "." + property;
      return "jsonLogic:" + provider.document() + " inputs:" + descriptions(arguments);
    }
  }

  public RuleBinding {
    inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
    outputs = Collections.unmodifiableMap(new TreeMap<>(outputs == null ? Map.of() : outputs));
    if (versioned != null) {
      if (allow != null && !allow.equals("allowed")) throw new IllegalArgumentException("Versioned binding requires allow: allowed");
      allow = "allowed";
    } else if (allow == null && outputs.isEmpty()) {
      allow = "$";
    }
    int selected = (plan == null ? 0 : 1) + (composition == null ? 0 : 1) + (versioned == null ? 0 : 1);
    if (selected != 1) {
      throw new IllegalArgumentException("Expected exactly one rule, composition or selector");
    }
    if (archive != null && versioned == null) throw new IllegalArgumentException("Only versioned decisions can be archived");
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
      VersionedPlan versioned, String allow, Map<String, RuleOutput> outputs) {
    this(name, inputs, plan, composition, versioned, allow, outputs, null, null);
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition,
      String allow, Map<String, RuleOutput> outputs) {
    this(name, inputs, plan, composition, null, allow, outputs);
  }

  public RuleBinding(String name, Map<String, Source> inputs, Plan plan, RuleComposition composition) {
    this(name, inputs, plan, composition, "$", Map.of());
  }

  public RuleBinding(String name, Map<String, String> inputs, Plan plan) {
    this(name, proposed(inputs), plan, null);
  }

  private static Map<String, Source> proposed(Map<String, String> inputs) {
    Map<String, Source> sources = new LinkedHashMap<>();
    inputs.forEach((argument, property) -> sources.put(argument, new Source(Kind.PROPOSED, property, null)));
    return sources;
  }

  public boolean usesStored() {
    return inputs.values().stream().anyMatch(Source::usesStored);
  }

  /** The paths of the resources whose items the rule asks. */
  public Set<String> asks() {
    Set<String> asked = new TreeSet<>();
    inputs.values().stream().map(Source::asking).filter(Objects::nonNull).forEach(question -> asked.add(question.of()));
    return Collections.unmodifiableSet(asked);
  }

  public boolean usesJsonLogic() {
    return inputs.values().stream().anyMatch(source -> source.kind() == Kind.JSON_LOGIC);
  }

  /** Whether an input takes the first of several sources that has a value. */
  public boolean usesFirst() {
    return inputs.values().stream().anyMatch(source -> source.kind() == Kind.FIRST);
  }

  /** The properties of the stored item that the rule needs. Where something stands in for a missing one, it does not. */
  Set<String> storedProperties() {
    Set<String> properties = new TreeSet<>();
    inputs.values().stream().filter(source -> source.kind() != Kind.FIRST).forEach(source -> source.properties(Kind.STORED, properties));
    return Collections.unmodifiableSet(properties);
  }

  /** The properties of the proposal that the rule reads. */
  public Set<String> proposedProperties() {
    return properties(Kind.PROPOSED);
  }

  private Set<String> properties(Kind kind) {
    Set<String> properties = new TreeSet<>();
    inputs.values().forEach(source -> source.properties(kind, properties));
    return Collections.unmodifiableSet(properties);
  }

  /** What a caller hears when the rule says no. */
  public String rejection() {
    return refusal == null ? "Rule '" + name + "' rejected the proposal" : refusal.message();
  }

  /** What a rejection is about. If nobody has said it, any value that comes from the caller may be the reason. */
  public Set<String> rejected() {
    if (refusal != null) return refusal.property() == null ? Set.of() : Set.of(refusal.property());
    Set<String> properties = new TreeSet<>(properties(Kind.PROPOSED));
    properties.addAll(properties(Kind.INPUT));
    return Collections.unmodifiableSet(properties);
  }

  public Map<String, String> inputDescriptions() {
    return descriptions(inputs);
  }

  private static Map<String, String> descriptions(Map<String, Source> sources) {
    Map<String, String> descriptions = new TreeMap<>();
    sources.forEach((name, source) -> descriptions.put(name, source.description()));
    return descriptions;
  }

  public Map<String, String> outputPaths() {
    Map<String, String> paths = new TreeMap<>();
    outputs.forEach((name, output) -> paths.put(name, output.path()));
    return paths;
  }

  public boolean hasOutputs() {
    return !outputs.isEmpty();
  }

  /** Evaluate the rule, check its verdict and project detached values for the write. */
  Decision apply(ObjectNode proposal, ObjectNode stored, Question.Answers answers) {
    return decide(new Facts(proposal, stored, null), answers);
  }

  /** Ends the call if the rule does not allow the action. */
  List<Question.Answered> judge(ObjectNode stored, ObjectNode input, Question.Answers answers) {
    return decide(new Facts(null, stored, input), answers).asked();
  }

  private Decision decide(Facts given, Question.Answers answers) {
    ObjectNode others = JsonNodeFactory.instance.objectNode();
    List<Question.Answered> asked = new ArrayList<>();
    inputs.forEach((argument, source) -> {
      RuleQuestion asking = source.asking(given);
      if (asking == null) return;
      if (answers == null) throw new IllegalStateException("Rule '" + name + "' asks other items, which this use case does not support");
      Question question = asking.with(given);
      JsonNode answer = answers.answer(question);
      // Only a question by a reference has no answer. A sum and a count always have one.
      if (answer == null) throw Problem.unknownItems(List.of(new Problem.Error(question.reference(), "names no item of " + question.of())));
      others.set(argument, answer);
      asked.add(new Question.Answered(question, answer));
    });
    return new Decision(apply(new Facts(given.proposal(), given.stored(), given.input(), others), true), List.copyOf(asked));
  }

  /** Startup examples execute the same binding without recording an operational decision. */
  void check(Facts facts, boolean expectedAllowed, ObjectNode expectedOutputs) {
    try {
      ObjectNode actual = apply(facts, false);
      if (!expectedAllowed) throw new IllegalArgumentException("expected a rejected proposal");
      if (!actual.properties().stream().map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet())
          .equals(expectedOutputs.properties().stream().map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()))) {
        throw new IllegalArgumentException("expected the mapped output fields " + outputs.keySet());
      }
      expectedOutputs.properties().forEach(field -> {
        if (!Kernel.value(scalar(actual.get(field.getKey()))).equals(Kernel.value(scalar(field.getValue())))) {
          throw new IllegalArgumentException("unexpected example output '" + field.getKey() + "'");
        }
      });
    } catch (Problem rejection) {
      if (rejection.status != 422 || expectedAllowed || !expectedOutputs.isEmpty()) {
        throw new IllegalArgumentException("expected an approved proposal with its outputs", rejection);
      }
    } catch (IllegalStateException failure) {
      throw new IllegalArgumentException("binding example could not be evaluated", failure);
    }
  }

  private ObjectNode apply(Facts given, boolean record) {
    Map<String, Object> facts = new LinkedHashMap<>();
    try {
      inputs.forEach((argument, source) -> facts.put(argument, source.read(argument, given)));
      Object result = evaluate(facts);
      if (archive != null) {
        String evidence = record
            ? DecisionArchive.at(archive).record(versioned.release(), versioned.documents(),
                name, facts, result, inputDescriptions(), allow, outputPaths())
            : DecisionArchive.identify(versioned.release(), versioned.documents(),
                name, facts, result, inputDescriptions(), allow, outputPaths());
        result = DecisionArchive.withEvidence(result, evidence);
      }
      if (allow != null && !Kernel.bool(RuleOutput.select(result, allow))) {
        throw new Problem(422, rejection(), rejected().stream().map(property -> new Problem.Error(property, rejection())).toList());
      }
      ObjectNode values = JsonNodeFactory.instance.objectNode();
      for (var output : outputs.entrySet()) {
        values.set(output.getKey(), outputNode(output.getValue().convert(result)));
      }
      return values;
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException("Rule '" + name + "' could not be evaluated", error);
    }
  }

  public Object evaluate(Map<String, ?> facts) {
    if (versioned != null) return versioned.run(facts);
    if (composition != null) return composition.run(facts);
    return plan.run(facts);
  }

  private static JsonNode outputNode(Object value) {
    return switch (value) {
      case Long integer -> JsonNodeFactory.instance.numberNode(integer.longValue());
      case BigDecimal number -> JsonNodeFactory.instance.numberNode(number);
      case String text -> JsonNodeFactory.instance.textNode(text);
      case Boolean bool -> JsonNodeFactory.instance.booleanNode(bool);
      default -> throw new IllegalArgumentException("Missing or unsupported scalar rule output");
    };
  }

  /** A fact as a rule takes it. A list or an object goes in as a whole. */
  static Object fact(JsonNode value) {
    return value != null && value.isContainerNode() ? inside(value) : scalar(value);
  }

  private static Object inside(JsonNode value) {
    if (value.isNull()) return null;
    if (value.isArray()) {
      List<Object> entries = new ArrayList<>();
      value.forEach(entry -> entries.add(inside(entry)));
      return entries;
    }
    if (!value.isObject()) return scalar(value);
    Map<String, Object> fields = new LinkedHashMap<>();
    value.properties().forEach(field -> fields.put(field.getKey(), inside(field.getValue())));
    return fields;
  }

  static Object scalar(JsonNode value) {
    if (value != null) {
      if (value.isNumber()) return value.decimalValue();
      if (value.isBoolean()) return value.booleanValue();
      if (value.isTextual()) return value.textValue();
    }
    throw new IllegalArgumentException("Missing or unsupported scalar rule input");
  }
}
