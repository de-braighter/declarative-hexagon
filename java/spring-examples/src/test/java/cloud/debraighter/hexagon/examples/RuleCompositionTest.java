package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.CompositionSource;
import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.rules.RuleComposition;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static cloud.debraighter.hexagon.examples.GeneratedRules.*;
import static cloud.debraighter.hexagon.examples.RuleExampleData.*;
import static org.junit.jupiter.api.Assertions.*;

/** Whole-rule composition preserves guards and shares each dependency within one request. */
class RuleCompositionTest {
  private static final Path DOCUMENT = RENEWAL.resolve("compositions.yaml");
  private static final List<String> POLICIES = List.of("renewal", "renewal15", "renewal20");
  private static final Map<String, Object> EXAMPLE = Map.of("operation", "Renew", "previousMonths", 60,
      "months", 48, "score", 70, "overdueDays", 30, "years", 5, "listCents", 10000, "costCents", 7500);
  @TempDir Path directory;

  @Test
  void renewalComposesCompleteRulesAndReusesTheCompositionsInBothPaths() throws Exception {
    Path sources = directory.resolve("sources");
    var paths = libraries(directory);
    Map<String, Map<String, RuleComposition>> compositions = new LinkedHashMap<>();
    Map<String, Map<String, Kernel.Plan>> policies = new LinkedHashMap<>();
    for (String policy : POLICIES) {
      Map<String, Kernel.Plan> library = RuleCompiler.compile(paths.get(policy), schemas());
      Map<String, RuleComposition> linked = RuleComposition.compile(DOCUMENT, library);
      policies.put(policy, library);
      compositions.put(policy, linked);
      for (var entry : linked.entrySet()) {
        CompositionSource.write(entry.getValue(), packageName(policy), className(entry.getKey()), sources);
      }
      checkSchedule(linked, sources, policy);
    }

    // Tighten a constituent guard while leaving the direct control unchanged.
    Path tightenedPath = Files.writeString(directory.resolve("tightened.yaml"),
        Files.readString(paths.get("renewal")).replace("guard: years >= 0", "guard: years >= 6"));
    var tightened = RuleCompiler.compile(tightenedPath, schemas());
    var tightenedGraph = RuleComposition.compile(DOCUMENT, tightened);
    for (var entry : tightenedGraph.entrySet()) {
      CompositionSource.write(entry.getValue(), packageName("tightened"), className(entry.getKey()), sources);
    }

    try (var generated = compile(sources, directory)) {
      assertSame(ClassLoader.getPlatformClassLoader(), generated.getParent());
      assertThrows(ClassNotFoundException.class, () -> generated.loadClass(RuleComposition.class.getName()));
      int checked = 0;
      for (String line : Files.readAllLines(FIXTURES.resolve("cases.jsonl"))) {
        JsonNode row = JSON.readTree(line);
        String policy = row.required("library").asText();
        if (!POLICIES.contains(policy)) continue;
        Map<String, Object> facts = JSON.convertValue(row.required("facts"), FACTS);
        Map<String, Object> expected = JSON.convertValue(row.required("expected"), FACTS);
        checkConsumers(compositions.get(policy), generated, policy, facts, expected, true);
        checked++;
      }
      assertEquals(720, checked);

      for (int i = 0; i < POLICIES.size(); i++) {
        String policy = POLICIES.get(i);
        Object price = number(List.of("9000", "8500", "8000").get(i));
        String decision = List.of("Accept", "Review", "Decline").get(i);
        Map<String, Object> offer = Map.of("discountPct", number(Integer.toString(10 + i * 5)),
            "netCents", price, "decision", decision);
        Map<String, Object> marginFacts = Map.of("netCents", List.of(9000, 8500, 8000).get(i), "costCents", 7500);
        Object margin = Map.of("$number", List.of("50/3", "200/17", "25/4").get(i));
        assertEquals(margin, canonical(policies.get(policy).get("marginPct").run(marginFacts)));
        assertEquals(margin, canonical(invoke(generated.loadClass(packageName(policy) + ".Rule_marginPct"), marginFacts)));
        checkConsumers(compositions.get(policy), generated, policy, EXAMPLE, offer, true);
        checkConsumers(compositions.get(policy), generated, policy, EXAMPLE, offer, false);

        Map<String, Object> cheaper = new LinkedHashMap<>(EXAMPLE);
        cheaper.put("years", 4);
        checkConsumers(compositions.get(policy), generated, policy, cheaper,
            Map.of("discountPct", number("0"), "netCents", number("10000"), "decision", "Accept"), true);
        rejectInvalidFacts(compositions.get(policy), generated, policy);
      }
      assertEquals("Accept", tightened.get("renewal").run(EXAMPLE));
      for (String consumer : List.of("offer", "decision", "renewal", "protectedRenewal", "manualRenewal")) {
        var plan = tightenedGraph.get(consumer);
        Map<String, Object> facts = withSigned(plan, EXAMPLE, true);
        reject(plan, generated.loadClass(packageName("tightened") + "." + className(consumer)), facts,
            "outside domain");
      }
      System.out.println("Runtime and generated Java matched eight renewal consumers across 720 scenarios and three discount policies.");
    }
  }

  private static void checkConsumers(Map<String, RuleComposition> graphs, ClassLoader generated,
      String policy, Map<String, Object> facts, Map<String, Object> offer, boolean signed) throws Exception {
    String decision = (String) offer.get("decision");
    boolean activate = decision.equals("Accept") && signed;
    Object review = decision.equals("Review") ? offer.get("netCents") : number("0");
    var instructions = Map.of("decision", decision, "activate", activate, "reviewCents", review);
    var assessment = Map.of("quote", offer, "instructions", instructions);
    Map<String, Object> expected = Map.of("offer", offer, "decision", decision, "activation", activate,
        "review", review, "instructions", instructions, "renewal", assessment,
        "protectedRenewal", Map.of("assessment", assessment, "allowed", activate,
            "previousCapCents", number(facts.get("listCents").toString())),
        "manualRenewal", Map.of("assessment", assessment, "allowed", activate, "decision", decision,
            "previousCapCents", number(facts.get("listCents").toString())));

    for (var graph : graphs.entrySet()) {
      Map<String, Object> supplied = withSigned(graph.getValue(), facts, signed);
      Object answer = canonical(graph.getValue().run(supplied));
      Object emitted = canonical(invoke(generated.loadClass(packageName(policy) + "." + className(graph.getKey())), supplied));
      assertEquals(expected.get(graph.getKey()), answer, policy + "/" + graph.getKey());
      assertEquals(answer, emitted, policy + "/" + graph.getKey());
    }
  }

  private static Map<String, Object> withSigned(RuleComposition plan, Map<String, Object> facts, boolean signed) {
    var supplied = new LinkedHashMap<>(facts);
    if (plan.inputs().containsKey("signed")) supplied.put("signed", signed);
    if (plan.inputs().containsKey("previousCapCents")) supplied.put("previousCapCents", facts.get("listCents"));
    if (plan.inputs().containsKey("manual")) supplied.put("manual", false);
    return supplied;
  }

  private static void checkSchedule(Map<String, RuleComposition> graphs, Path sources, String policy) throws Exception {
    var renewal = graphs.get("renewal");
    List<String> ordered = renewal.order().stream().map(Kernel.Plan::name).toList();
    assertEquals(11, ordered.size());
    assertEquals(ordered.size(), Set.copyOf(ordered).size());
    assertEquals("combinedRenewal", ordered.getLast());
    Set<String> available = new java.util.HashSet<>(renewal.inputs().keySet());
    for (var step : renewal.order()) {
      assertTrue(available.containsAll(step.inputs().keySet()), step::name);
      assertTrue(available.add(step.name()), step::name);
    }
    Path folder = sources.resolve(packageName(policy).replace('.', '/'));
    String source = Files.readString(folder.resolve(className("renewal") + ".java"));
    for (String name : ordered) {
      assertEquals(1, source.split(java.util.regex.Pattern.quote("Rule_" + name + ".run("), -1).length - 1, name);
    }
    Set<String> sharedRules = graphs.values().stream().flatMap(graph -> graph.order().stream())
        .map(Kernel.Plan::name).collect(Collectors.toSet());
    try (var files = Files.list(folder)) {
      assertEquals(sharedRules.size(), files.filter(file -> file.getFileName().toString().startsWith("Rule_")).count());
    }
  }

  private static void rejectInvalidFacts(Map<String, RuleComposition> plans, ClassLoader generated, String policy)
      throws Exception {
    var plan = plans.get("renewal");
    Class<?> emitted = generated.loadClass(packageName(policy) + "." + className("renewal"));
    var facts = withSigned(plan, EXAMPLE, true);
    var forged = new LinkedHashMap<>(facts);
    forged.put("creditOK", true);
    reject(plan, emitted, forged, "expected exactly these inputs");
    var missing = new LinkedHashMap<>(facts);
    missing.remove("signed");
    reject(plan, emitted, missing, "expected exactly these inputs");
    for (var change : List.of(Map.of("operation", "Other"), Map.of("score", "high"), Map.of("signed", "yes"))) {
      var invalid = new LinkedHashMap<>(facts);
      invalid.putAll(change);
      reject(plan, emitted, invalid, null);
    }
    for (var change : List.of(Map.of("months", 0), Map.of("previousMonths", 61), Map.of("score", 101),
        Map.of("overdueDays", -1), Map.of("years", -1), Map.of("listCents", 0), Map.of("costCents", -1))) {
      var invalid = new LinkedHashMap<>(facts);
      invalid.putAll(change);
      reject(plan, emitted, invalid, "outside domain");
    }
    var lateInvalid = new LinkedHashMap<>(facts);
    lateInvalid.put("months", 0);
    lateInvalid.put("signed", "yes");
    reject(plan, emitted, lateInvalid, "signed: expected boolean");
  }

  private static void reject(RuleComposition plan, Class<?> generated, Map<String, ?> facts, String message) {
    var runtime = assertThrows(IllegalArgumentException.class, () -> plan.run(facts));
    var emitted = assertThrows(InvocationTargetException.class, () -> invoke(generated, facts));
    assertInstanceOf(IllegalArgumentException.class, emitted.getCause());
    if (message != null) assertTrue(runtime.getMessage().contains(message), runtime::getMessage);
    assertEquals(runtime.getMessage(), emitted.getCause().getMessage());
  }

  @Test
  void invalidCompositionGraphsFailBeforeAnyDecision() throws Exception {
    String text = Files.readString(RENEWAL.resolve("rules.yaml"));
    for (var mutant : List.of(
        List.of("creditOK:\n", "renamedCredit:\n", "unknown"),
        List.of("{creditOK: boolean, years:", "{creditOK: boolean, route: [Accept, Review, Decline], years:", "cycle"),
        List.of("returns: integer\n  result: &discount", "returns: number\n  result: &discount", "incompatible"),
        List.of("returns: integer\n  result: &discount", "result: &discount", "declared return"))) {
      var file = Files.writeString(directory.resolve("mutant.yaml"), text.replace(mutant.get(0), mutant.get(1)));
      var library = RuleCompiler.compile(file, schemas());
      var error = assertThrows(IllegalArgumentException.class,
          () -> RuleComposition.link(library, "route", EXAMPLE.keySet()));
      assertTrue(error.getMessage().contains(mutant.get(2)), error::getMessage);
    }
    var library = RuleCompiler.compile(RENEWAL.resolve("rules.yaml"), schemas());
    var ambiguous = new java.util.HashSet<>(EXAMPLE.keySet());
    ambiguous.add("creditOK");
    var error = assertThrows(IllegalArgumentException.class, () -> RuleComposition.link(library, "route", ambiguous));
    assertTrue(error.getMessage().contains("ambiguous"), error::getMessage);
    var unused = new java.util.HashSet<>(EXAMPLE.keySet());
    unused.add("unlisted");
    error = assertThrows(IllegalArgumentException.class, () -> RuleComposition.link(library, "route", unused));
    assertTrue(error.getMessage().contains("unused"), error::getMessage);
    for (String yaml : List.of("bad: {root: route, inputs: [months, months]}",
        "bad: {root: missing, inputs: []}", "bad: {root: route, inputs: [], extra: x}",
        "bad: {root: route, inputs: []}\nbad: {root: route, inputs: []}")) {
      var file = Files.writeString(directory.resolve("bad.yaml"), yaml);
      assertThrows(IllegalArgumentException.class, () -> RuleComposition.compile(file, library), yaml);
    }
    var mismatchFile = Files.writeString(directory.resolve("fact-mismatch.yaml"), """
        left:
          inputs: {fact: integer}
          returns: boolean
          result: fact > 0
        right:
          inputs: {fact: string}
          returns: boolean
          result: fact == 'yes'
        root:
          inputs: {left: boolean, right: boolean}
          result: left and right
        """);
    var mismatched = RuleCompiler.compile(mismatchFile);
    var mismatch = assertThrows(IllegalArgumentException.class,
        () -> RuleComposition.link(mismatched, "root", Set.of("fact")));
    assertTrue(mismatch.getMessage().contains("incompatible source 'fact'"), mismatch::getMessage);
  }

  @Test
  void generatedCompositionsShareOneReleaseWithoutOverwritingHandwrittenCode() throws Exception {
    var original = RuleCompiler.compile(RENEWAL.resolve("rules.yaml"), schemas());
    var paths = libraries(directory);
    var changed = RuleCompiler.compile(paths.get("renewal15"), schemas());
    var graph = RuleComposition.compile(DOCUMENT, original);
    var other = RuleComposition.compile(DOCUMENT, changed);
    Path sources = directory.resolve("sources");
    CompositionSource.write(graph.get("offer"), "generated.release", "Offer", sources);
    Path folder = sources.resolve("generated/release");
    Path discount = folder.resolve("Rule_discountPct.java");
    String originalSource = Files.readString(discount);
    CompositionSource.write(graph.get("renewal"), "generated.release", "Renewal", sources);
    CompositionSource.write(graph.get("offer"), "generated.release", "Offer", sources);
    assertEquals(originalSource, Files.readString(discount));
    assertThrows(java.io.IOException.class,
        () -> CompositionSource.write(other.get("offer"), "generated.release", "OtherOffer", sources));
    assertEquals(originalSource, Files.readString(discount));
    assertTrue(Files.notExists(folder.resolve("OtherOffer.java")));
    assertThrows(java.io.IOException.class,
        () -> RuleSource.write(changed.get("discountPct"), "generated.release", "Rule_discountPct", sources));
    assertEquals(originalSource, Files.readString(discount));
    RuleSource.write(original.get("discountPct"), "generated.release", "StandaloneDiscount", sources);
    assertTrue(Files.exists(folder.resolve("StandaloneDiscount.java")));
    Path handwritten = Files.writeString(folder.resolve("Manual.java"), "class Manual {}");
    assertThrows(java.io.IOException.class,
        () -> CompositionSource.write(graph.get("offer"), "generated.release", "Manual", sources));
    assertEquals("class Manual {}", Files.readString(handwritten));

    var caseOnly = RuleCompiler.compile(Files.writeString(directory.resolve("case.yaml"), """
        Sample: {inputs: {}, returns: boolean, result: true}
        sample: {inputs: {}, returns: boolean, result: false}
        """));
    CompositionSource.write(RuleComposition.link(caseOnly, "Sample", Set.of()), "generated.release", "First", sources);
    assertThrows(java.io.IOException.class,
        () -> CompositionSource.write(RuleComposition.link(caseOnly, "sample", Set.of()), "generated.release", "Second", sources));
    assertTrue(Files.notExists(folder.resolve("Second.java")));
  }

  private static String packageName(String policy) {
    return "generated.renewal." + policy;
  }

  private static String className(String composition) {
    return "Composition_" + composition;
  }
}
