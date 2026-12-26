package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.YamlFiles;
import cloud.debraighter.hexagon.YamlVersions;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a package says of itself in its package.yaml.
 *
 * @param version the version of the application, such as 1.5.0
 * @param hexagon the version of this project that the package was checked with, as major.minor
 * @param agents whether agents find the application at /mcp
 */
public record Manifest(String name, String version, String hexagon, boolean agents) {
  private static final ObjectMapper YAML = YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private static final List<String> MEMBERS = List.of("name", "version", "hexagon", "agents");
  private static final String NUMBER = "(0|[1-9]\\d*)";

  /** @param words name a wrong text */
  private record TextForm(String member, Pattern pattern, String words) {}

  private static final List<TextForm> TEXT_FORMS = List.of(
      new TextForm("name", Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*"),
          "name must be small letters, digits and hyphens, such as book-shop"),
      new TextForm("version", Pattern.compile(NUMBER + "\\." + NUMBER + "\\." + NUMBER + "(-[0-9A-Za-z-]+(\\.[0-9A-Za-z-]+)*)?"),
          "version must have three numbers, such as 1.5.0"),
      new TextForm("hexagon", Pattern.compile(NUMBER + "\\." + NUMBER), "hexagon must be two numbers in quotes, such as \"0.1\""));

  /**
   * @param build the version of this build, which the package must fit
   * @param problems gets everything that is wrong with the file
   * @return null if anything is
   */
  public static Manifest read(Path file, String build, List<String> problems) {
    JsonNode content;
    try {
      YamlVersions.check(file);
      content = YamlFiles.tree(YAML, file);
    } catch (IOException e) {
      problems.add("the file cannot be read as YAML");
      return null;
    }
    List<String> found = mistakes(content);
    problems.addAll(found);
    if (!found.isEmpty()) return null;
    Manifest manifest = new Manifest(content.path("name").asText(), content.path("version").asText(),
        content.path("hexagon").asText(), content.path("agents").asBoolean());
    if (manifest.fits(build)) return manifest;
    String[] own = build.split("\\.");
    problems.add("the package asks for version " + manifest.hexagon + " of Declarative Hexagon, and this is " + own[0] + "." + own[1]);
    return null;
  }

  private static List<String> mistakes(JsonNode content) {
    if (!content.isObject()) return List.of("the file must hold name, version and hexagon");
    List<String> mistakes = new ArrayList<>();
    for (TextForm form : TEXT_FORMS) {
      JsonNode value = content.path(form.member());
      if (value.isMissingNode() || value.isNull()) mistakes.add(form.member() + " is missing");
      else if (!value.isTextual() || !form.pattern().matcher(value.asText()).matches()) mistakes.add(form.words());
    }
    if (content.has("agents") && !content.path("agents").isBoolean()) mistakes.add("agents must be true or false");
    content.fieldNames().forEachRemaining(member -> {
      if (!MEMBERS.contains(member)) mistakes.add(member + " is unknown, known are " + String.join(", ", MEMBERS));
    });
    return mistakes;
  }

  /** Before 1.0, every minor version may change what a package can rely on. */
  private boolean fits(String build) {
    String[] asked = hexagon.split("\\.");
    String[] own = build.split("\\.");
    int minor = Integer.parseInt(asked[1]);
    int ownMinor = Integer.parseInt(own[1]);
    return asked[0].equals(own[0]) && (own[0].equals("0") ? minor == ownMinor : minor <= ownMinor);
  }
}
