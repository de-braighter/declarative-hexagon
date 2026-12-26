package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Weaver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A package found in its folder. Everything in it has its place, so nobody has to name it.
 *
 * @param page the folder of another page, or null if the package brings none
 */
record PackageFolder(Path folder, Manifest manifest, Path weave, Path page) {
  private static final String MANIFEST = "package.yaml";
  private static final String WEAVE = "weave.yaml";
  private static final String PAGE = "page";
  /** Where the Node.js build finds hooks. Hooks in Java belong to a program of its own that embeds the starter. */
  private static final List<String> HOOKS = List.of("hooks.ts", "hooks.js");

  /** @param build the version of this build, which the package must fit */
  static PackageFolder read(Path folder, String build) throws WrongPackage {
    if (!Files.isDirectory(folder)) throw new WrongPackage(folder, List.of("there is no such folder"));
    Path file = folder.resolve(MANIFEST);
    if (!Files.exists(file)) throw new WrongPackage(folder, List.of(MANIFEST + " is missing"));
    List<String> problems = new ArrayList<>();
    Manifest manifest = Manifest.read(file, build, problems);
    if (!problems.isEmpty()) throw new WrongPackage(file, problems);
    Path weave = folder.resolve(WEAVE);
    if (!Files.exists(weave)) throw new WrongPackage(folder, List.of(WEAVE + " is missing"));
    try {
      problems.addAll(misplaced(folder.toRealPath(), Weaver.weaveFiles(weave)));
    } catch (IOException | IllegalArgumentException e) {
      throw new WrongPackage(e.getMessage());
    }
    if (!problems.isEmpty()) throw new WrongPackage(folder, problems);
    Path page = folder.resolve(PAGE);
    return new PackageFolder(folder, manifest, weave, Files.exists(page) ? page : null);
  }

  private static List<String> misplaced(Path root, Map<String, Path> weaveFiles) throws IOException {
    List<String> problems = new ArrayList<>();
    for (var part : weaveFiles.entrySet()) {
      Path file = part.getValue();
      // Also behind a link, since a package holds everything it needs.
      if (!file.toRealPath().startsWith(root)) problems.add("part " + part.getKey() + " lies outside of the package");
      for (String hooks : HOOKS) {
        if (Files.exists(file.resolveSibling(hooks))) {
          problems.add((part.getKey().isEmpty() ? "" : "part " + part.getKey() + ": ") + hooks
              + " holds hooks for Node.js, which this build cannot run");
        }
      }
    }
    return problems;
  }
}
