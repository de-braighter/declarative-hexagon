package cloud.debraighter.hexagon.examples;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.files.ApplicationFiles;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import cloud.debraighter.hexagon.ui.UiPages;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.ReadOnlyFileSystemException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/** An application whose files lie behind the port, here in memory, is read as one on the disk. */
class ApplicationFilesTest {
  private static final Path EXAMPLE = Path.of("../../example").toAbsolutePath().normalize();

  @TestFactory
  Stream<DynamicTest> readsEveryExampleAsFromTheDisk() throws IOException {
    ApplicationFiles files = ApplicationFiles.inMemory(contentsOf(EXAMPLE));
    try (Stream<Path> folders = Files.list(EXAMPLE)) {
      return folders.filter(folder -> Files.exists(folder.resolve("weave.yaml"))).sorted().toList().stream()
          .map(folder -> dynamicTest(folder.getFileName().toString(), () -> {
            Path inMemory = files.path(folder.getFileName() + "/weave.yaml");
            assertEquals(modelOf(folder.resolve("weave.yaml")), modelOf(inMemory));
          }));
    }
  }

  @Test
  void startsAnApplication() throws Exception {
    Map<String, byte[]> contents = Map.of(
        "openapi.yaml", Files.readAllBytes(EXAMPLE.resolve("masterdata/catalog/openapi.yaml")),
        "weave.yaml", "openapi: openapi.yaml\nresources: { /products: {} }".getBytes(UTF_8));
    JdbcDataSource database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:application-files;DB_CLOSE_DELAY=-1");
    Registry registry = new Registry(RestDelegate.aspect(), CrudDelegate.aspect(), SqlStoreDelegate.aspect(database));
    Map<String, Weaver.Woven> woven = Weaver.weave(ApplicationFiles.inMemory(contents).path("weave.yaml"), registry);
    try (Server server = new Server(0, woven)) {
      assertEquals(200, new Http(server.uri()).send("GET", "/products", "").status());
    }
  }

  @Test
  void takesAPage() throws IOException {
    ApplicationFiles files = ApplicationFiles.inMemory(Map.of(
        "page/index.html", "<p>Mine</p>".getBytes(UTF_8), "page/look/own.css", "p {}".getBytes(UTF_8)));
    var drawn = UiPages.pages(files.path("page"))
        .files(Declarations.read(EXAMPLE.resolve("tasks/weave.yaml")), new ArrayList<>());
    assertTrue(drawn.values().stream().anyMatch(file -> new String(file.content(), UTF_8).equals("<p>Mine</p>")));
    assertTrue(drawn.keySet().stream().anyMatch(name -> name.endsWith("look/own.css")));
  }

  @Test
  void namesWhatIsMissing() {
    Path weave = ApplicationFiles.inMemory(Map.of(
        "weave.yaml", "openapi: openapi.yaml\nresources: { /tasks: {} }".getBytes(UTF_8))).path("weave.yaml");
    Exception refused = assertThrows(Exception.class, () -> Weaver.weave(weave, new Registry(RestDelegate.aspect())));
    assertTrue(refused.getMessage().contains("/openapi.yaml"), refused.getMessage());
  }

  /** A path leads nowhere but to these files, and changes none. */
  @Test
  void onlyReadsAndStaysAmongTheFiles() throws IOException {
    Path file = ApplicationFiles.inMemory(Map.of("a/b.txt", "text".getBytes(UTF_8))).path("a/b.txt");
    assertArrayEquals("text".getBytes(UTF_8), Files.readAllBytes(file));
    assertEquals(file, file.resolveSibling("../../../a/./b.txt").normalize());
    assertEquals("../b.txt", file.resolveSibling("c").relativize(file).toString());
    assertTrue(Files.isDirectory(file.getParent()));
    assertFalse(Files.exists(file.resolve("/etc/passwd")));
    assertThrows(NoSuchFileException.class, () -> Files.readString(file.resolveSibling("c.txt")));
    assertThrows(ReadOnlyFileSystemException.class, () -> Files.writeString(file, "other"));
    assertThrows(ReadOnlyFileSystemException.class, () -> Files.delete(file));
  }

  private static List<Object> modelOf(Path weave) throws IOException {
    Declarations declarations = Declarations.read(weave);
    JsonNode model = DeclarationsModel.of(declarations, weave.getParent());
    String folder = weave.getParent() + "/";
    return List.of(model, declarations.problems().stream().map(problem -> problem.replace(folder, "")).toList(),
        Weaver.weaveFiles(weave).keySet());
  }

  private static Map<String, byte[]> contentsOf(Path folder) throws IOException {
    Map<String, byte[]> contents = new TreeMap<>();
    try (Stream<Path> found = Files.walk(folder)) {
      for (Path file : found.filter(Files::isRegularFile).toList()) {
        contents.put(folder.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
      }
    }
    return contents;
  }
}
