package cloud.debraighter.hexagon.ui;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** A page for every resource of the contract, below /ui/. The browser gets a view of the declarations and draws it. */
public final class UiPages implements Pages {
  private static final String START = "/ui/";
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  /** What a browser has to be told about a file, by its ending. */
  private static final Map<String, String> TYPES = Map.ofEntries(Map.entry("html", "text/html; charset=utf-8"),
      Map.entry("css", "text/css; charset=utf-8"), Map.entry("js", "text/javascript; charset=utf-8"), Map.entry("mjs", "text/javascript; charset=utf-8"),
      Map.entry("json", "application/json"), Map.entry("txt", "text/plain; charset=utf-8"), Map.entry("svg", "image/svg+xml"),
      Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("webp", "image/webp"), Map.entry("ico", "image/x-icon"),
      Map.entry("woff2", "font/woff2"), Map.entry("ttf", "font/ttf"));
  private static final String INDEX = "index.html";

  /** The files that draw the view, by their path below the start. */
  private final Map<String, File> drawing;

  private UiPages(Map<String, File> drawing) {
    this.drawing = drawing;
  }

  public static Aspect aspect() {
    Pages own = pages();
    return registry -> registry.pages(own);
  }

  /** The own page, without a registry, as the shared cases of the page ask it. */
  public static Pages pages() {
    try {
      Map<String, File> own = Map.of("", file(INDEX, "text/html"), "ui.css", file("ui.css", "text/css"),
          "ui.js", file("ui.js", "text/javascript"), "fields.js", file("fields.js", "text/javascript"),
          "layout.js", file("layout.js", "text/javascript"), "words.js", file("words.js", "text/javascript"),
          "lists.js", file("lists.js", "text/javascript"), "start.js", file("start.js", "text/javascript"),
          "own.js", file("own.js", "text/javascript"));
      return new UiPages(own);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * The same view, drawn by a page of somebody else. It is as public as the own one, and whoever runs the
   * application trusts it: it acts as the person who has it open. The files are read once, now.
   *
   * @param folder with an index.html
   */
  public static Aspect aspect(Path folder) throws IOException {
    Pages pages = pages(folder);
    return registry -> registry.pages(pages);
  }

  /**
   * The page of the folder, without a registry, as the shared cases of the page ask it. Its files are judged in the
   * order of their names, so the first that is refused is the same on every platform.
   */
  public static Pages pages(Path folder) throws IOException {
    if (!Files.isDirectory(folder)) throw new IllegalArgumentException(folder + " is no folder");
    Map<String, File> drawing = new TreeMap<>();
    Path root = folder.toRealPath();
    List<Path> paths;
    try (Stream<Path> found = Files.walk(root)) {
      paths = found.sorted(Comparator.comparing(path -> nameOf(root, path))).toList();
    }
    for (Path path : paths) {
      String name = nameOf(root, path);
      if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) continue;
      int dot = name.lastIndexOf('.');
      String type = dot < 0 ? null : TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
      // Whatever else lies there was not meant for everybody, and neither is what a link leads to.
      if (Files.isSymbolicLink(path)) throw new IllegalArgumentException(folder + ": " + name + " is a link, and a page has files only");
      if (type == null || ("/" + name).contains("/.") || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
        throw new IllegalArgumentException(folder + ": " + name + " is no file of a page");
      }
      if (Set.of("app.json", "person.json").contains(name)) throw new IllegalArgumentException(folder + ": " + name + " comes from the application");
      drawing.put(name.equals(INDEX) ? "" : name, new File(type, Files.readAllBytes(path)));
    }
    if (!drawing.containsKey("")) throw new IllegalArgumentException(folder + " has no " + INDEX);
    return new UiPages(drawing);
  }

  private static String nameOf(Path root, Path path) {
    return root.relativize(path).toString().replace('\\', '/');
  }

  @Override
  public Map<String, File> files(Declarations declarations, List<String> problems) {
    // An application that lives on messages only has nobody to show a page to.
    if (declarations.resources().values().stream().noneMatch(Resource::http)) return Map.of();
    try {
      List<String> mistakes = new ArrayList<>();
      View drawn = new View(declarations, differences(declarations, mistakes), mistakes);
      JsonNode view = drawn.draw();
      // A field that is also a search is looked at twice.
      mistakes.stream().distinct().forEach(problems::add);
      Map<String, File> files = new HashMap<>();
      drawing.forEach((name, file) -> files.put(START + name, file));
      drawn.ownFiles().forEach((name, file) -> files.put(START + name, file));
      files.put(START + "person.json", PERSON);
      files.put(START + "app.json", new File("application/json", new ObjectMapper().writeValueAsBytes(view)));
      return files;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** What the file of the application says. A mistake in its form is reported with its place. */
  private static JsonNode differences(Declarations declarations, List<String> problems) throws IOException {
    if (declarations.ui() == null) return YAML.createObjectNode();
    JsonNode differences = UiFile.read(declarations.ui(), problems);
    if (differences.isMissingNode() || differences.isNull()) return YAML.createObjectNode();
    try (InputStream schema = UiPages.class.getResourceAsStream("/ui.schema.json")) {
      JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(differences).stream()
          .map(mistake -> "ui: " + mistake.getMessage()).sorted().forEach(problems::add);
    }
    return differences;
  }

  private static File file(String name, String type) throws IOException {
    try (InputStream stream = UiPages.class.getResourceAsStream("/hexagon-ui/" + name)) {
      return new File(type + "; charset=utf-8", stream.readAllBytes());
    }
  }
}
