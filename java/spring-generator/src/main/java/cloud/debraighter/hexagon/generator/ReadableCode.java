package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.RuleBinding;
import cloud.debraighter.hexagon.rules.ExactValues;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** Writes the application as Spring developers would: a package per resource, and next to them what they share. */
final class ReadableCode {
  private final Declarations declarations;
  private final String packageName;
  private final String application;
  private final String header;
  private final List<String> problems;
  private final Path project;

  ReadableCode(Declarations declarations, String packageName, String application, String header, List<String> problems, Path project) {
    this.declarations = declarations;
    this.packageName = packageName;
    this.application = application;
    this.header = header;
    this.problems = problems;
    this.project = project;
  }

  /** Adds the files by their path below the package of the application. */
  void write(Map<String, String> files) throws IOException {
    boolean http = Generator.http(declarations);
    boolean messages = Generator.messages(declarations);
    Map<String, String> shared = new TreeMap<>();
    shared.put(application, Generator.application(application));
    Map<String, String> sharedTypes = new TreeMap<>(Map.of("Page", packageName, "MessageBroker", packageName));
    boolean hasRules = declarations.resources().values().stream().anyMatch(resource -> !resource.ruleBindings().isEmpty());
    boolean hasProjections = declarations.resources().values().stream().flatMap(resource -> resource.ruleBindings().values().stream())
        .anyMatch(binding -> binding.hasOutputs() || binding.allow() != null && !binding.allow().equals("$"));
    boolean hasJsonLogic = declarations.resources().values().stream().flatMap(resource -> resource.ruleBindings().values().stream())
        .anyMatch(RuleBinding::usesJsonLogic);
    var archived = declarations.resources().values().stream().flatMap(resource -> resource.ruleBindings().values().stream())
        .filter(binding -> binding.archive() != null).toList();
    if (hasRules) {
      String rulePackage = packageName + ".rulekernel";
      sharedTypes.put("Kernel", rulePackage);
      sharedTypes.put("ExactValues", rulePackage);
      if (hasProjections) sharedTypes.put("RuleOutput", rulePackage);
      if (hasJsonLogic) sharedTypes.put("JsonLogicProvider", rulePackage);
      if (!archived.isEmpty()) sharedTypes.put("DecisionArchive", rulePackage);
      Map<String, String> ruleClasses = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      declarations.resources().values().forEach(resource -> resource.ruleBindings().values().forEach(binding ->
          RuleCode.sharedClasses(binding).forEach((name, body) -> {
            String previous = ruleClasses.putIfAbsent(name, body);
            if (previous != null && !previous.equals(body)) {
              problems.add("Conflicting generated rule class '" + name + "'");
            }
          })));
      ruleClasses.forEach((name, body) -> sharedTypes.put(name, rulePackage));
      ruleClasses.forEach((name, body) -> files.put("rulekernel/" + name + ".java",
          Source.file("// " + header + "\n", rulePackage, sharedTypes, body)));
    }
    Map<String, String> enums = new TreeMap<>();
    StringBuilder tables = new StringBuilder();
    boolean lists = false;

    for (Resource resource : declarations.resources().values()) {
      for (String part : List.of(resource.delegates().usecase(), resource.delegates().driving())) {
        if (!part.equals(Registry.CRUD) && !part.equals(Registry.REST)) {
          problems.add(resource.path() + ": the readable code can replace the driven adapter only, not '" + part + "'. Use hooks or the slim application");
        }
      }
      if (!resource.references().isEmpty()) {
        problems.add(resource.path() + ": the readable code knows no references between resources. Use the slim application");
      }
      if (!resource.seen().isEmpty()) {
        problems.add(resource.path() + ": the readable code knows no properties that only some persons see. Use the slim application");
      }
      if (!resource.numbers().isEmpty()) {
        problems.add(resource.path() + ": the readable code knows no consecutive numbers. Use the slim application");
      }
      if (!resource.togethers().isEmpty()) {
        problems.add(resource.path() + ": the readable code knows no actions with several items. Use the slim application");
      }
      if (resource.actions().values().stream().anyMatch(action -> action.due() != null)) {
        problems.add(resource.path() + ": the readable code knows no actions that are due by themselves. Use the slim application");
      }
      if (resource.groups() != null) {
        problems.add(resource.path() + ": the readable code knows no groups of other items. Use the slim application");
      }
      if (resource.history() != null) {
        problems.add(resource.path() + ": the readable code knows no history of other items. Use the slim application");
      }
      if (resource.files() != null) {
        problems.add(resource.path() + ": the readable code knows no files at other items. Use the slim application");
        continue;
      }
      if (!resource.totals().isEmpty()) {
        problems.add(resource.path() + ": the readable code knows no totals of other items. Use the slim application");
        continue;
      }
      if (resource.ruleBindings().values().stream().anyMatch(RuleBinding::usesFirst)) {
        problems.add(resource.path() + ": the readable code knows no rules with a value that stands in for a missing one. Use the slim application");
        continue;
      }
      if (resource.asksOthers()) {
        problems.add(resource.path() + ": the readable code knows no rules that ask other items. Use the slim application");
        continue;
      }
      ResourceCode code = new ResourceCode(resource, declarations.channels(), http, problems, project);
      Map<String, String> types = code.write();
      String folder = resource.path().substring(resource.path().lastIndexOf('/') + 1).toLowerCase().replaceAll("[^a-z0-9]", "");
      if (!Names.valid(folder)) problems.add(resource.path() + ": '" + folder + "' cannot be the name of a package in Java");
      String below = packageName + "." + folder;
      types.forEach((type, body) -> {
        if (files.put(folder + "/" + type + ".java", Source.file("// " + header + "\n", below, sharedTypes, body)) != null) {
          problems.add(resource.path() + ": shares the package '" + folder + "' with another resource");
        }
      });
      code.enumParameters().forEach(type -> {
        if (enums.put(type, below) != null) problems.add("two resources have an enum " + type);
      });
      if (resource.delegates().driven().equals(Registry.SQL)) tables.append(code.table()).append('\n');
      lists |= types.values().stream().anyMatch(body -> body.contains("Page<"));
    }

    if (lists) shared.put("Page", SharedCode.PAGE);
    if (http || messages) shared.put("JsonConfiguration", SharedCode.JSON);
    if (http) {
      shared.put("Problems", SharedCode.problems(!tables.isEmpty()));
      shared.put("WebConfiguration", SharedCode.web(new ArrayList<>(new TreeSet<>(enums.keySet()))));
    }
    if (messages) {
      shared.put("MessageBroker", SharedCode.BROKER);
      shared.put("InProcessBroker", SharedCode.IN_PROCESS_BROKER);
    }
    if (!tables.isEmpty()) {
      shared.put("Schema", SharedCode.SCHEMA);
      files.put("schema.sql", "-- " + header + "\n" + tables.toString().stripTrailing() + "\n");
    }
    shared.forEach((type, body) -> files.put(type + ".java", Source.file("// " + header + "\n", packageName, enums, body)));
    if (hasRules && files.putIfAbsent("rulekernel/Kernel.java",
        RuleSource.helperSource(packageName + ".rulekernel", "// " + header + "\n")) != null) {
      problems.add("The rule kernel shares a generated class name");
    }
    if (hasRules && files.putIfAbsent("rulekernel/ExactValues.java",
        RuleSource.helperSource("ExactValues", packageName + ".rulekernel", "// " + header + "\n")) != null) {
      problems.add("The exact values helper shares a generated class name");
    }
    if (hasProjections && files.putIfAbsent("rulekernel/RuleOutput.java",
        RuleSource.helperSource("RuleOutput", packageName + ".rulekernel", "// " + header + "\n")) != null) {
      problems.add("The output binding shares a generated class name");
    }
    if (hasJsonLogic && files.putIfAbsent("rulekernel/JsonLogicProvider.java",
        RuleSource.helperSource("JsonLogicProvider", packageName + ".rulekernel", "// " + header + "\n")) != null) {
      problems.add("The JsonLogic provider shares a generated class name");
    }
    if (!archived.isEmpty()) {
      if (files.putIfAbsent("rulekernel/DecisionArchive.java",
          RuleSource.helperSource("DecisionArchive", packageName + ".rulekernel", "// " + header + "\n")) != null) {
        problems.add("The decision archive shares a generated class name");
      }
      for (var binding : archived) {
        String name = "rulekernel/" + RuleCode.archiveResource(binding);
        String contents = "// " + header + "\n" + ExactValues.encode(binding.versioned().documents());
        String previous = files.putIfAbsent(name, contents);
        if (previous != null && !previous.equals(contents)) problems.add("Conflicting release archive resource " + name);
      }
    }
  }
}
