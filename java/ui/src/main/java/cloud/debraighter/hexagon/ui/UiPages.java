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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A page for every resource of the contract, below /ui/. The browser gets a view of the declarations and draws it. */
public final class UiPages implements Pages {
  private static final String START = "/ui/";
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  private UiPages() {}

  public static Aspect aspect() {
    return registry -> registry.pages(new UiPages());
  }

  @Override
  public Map<String, File> files(Declarations declarations, List<String> problems) {
    // An application that lives on messages only has nobody to show a page to.
    if (declarations.resources().values().stream().noneMatch(Resource::http)) return Map.of();
    try {
      List<String> mistakes = new ArrayList<>();
      JsonNode view = new View(declarations, differences(declarations, mistakes), mistakes).draw();
      // A field that is also a search is looked at twice.
      mistakes.stream().distinct().forEach(problems::add);
      return Map.of(
          START, file("index.html", "text/html"),
          START + "ui.css", file("ui.css", "text/css"),
          START + "ui.js", file("ui.js", "text/javascript"),
          START + "fields.js", file("fields.js", "text/javascript"),
          START + "person.json", PERSON,
          START + "app.json", new File("application/json", new ObjectMapper().writeValueAsBytes(view)));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** What the file of the application says. A mistake in its form is reported with its place. */
  private static JsonNode differences(Declarations declarations, List<String> problems) throws IOException {
    if (declarations.ui() == null) return YAML.createObjectNode();
    JsonNode differences;
    try {
      differences = YAML.readTree(declarations.ui().toFile());
    } catch (IOException e) {
      problems.add("ui: " + e.getMessage());
      return YAML.createObjectNode();
    }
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
