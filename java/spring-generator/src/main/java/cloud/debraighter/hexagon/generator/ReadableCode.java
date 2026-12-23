package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import java.io.IOException;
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

  ReadableCode(Declarations declarations, String packageName, String application, String header, List<String> problems) {
    this.declarations = declarations;
    this.packageName = packageName;
    this.application = application;
    this.header = header;
    this.problems = problems;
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
    if (hasRules) {
      String rulePackage = packageName + ".rulekernel";
      sharedTypes.put("Kernel", rulePackage);
      if (hasProjections) sharedTypes.put("RuleOutput", rulePackage);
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
      ResourceCode code = new ResourceCode(resource, declarations.channels(), http, problems);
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
    if (hasProjections && files.putIfAbsent("rulekernel/RuleOutput.java",
        RuleSource.helperSource("RuleOutput", packageName + ".rulekernel", "// " + header + "\n")) != null) {
      problems.add("The output binding shares a generated class name");
    }
  }
}
