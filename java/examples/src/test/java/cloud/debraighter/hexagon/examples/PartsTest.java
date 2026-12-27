package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.ui.UiPages;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * The parts of an application against the Java build, and what only the Java build has: a registry of code for
 * each part, given by the caller of the weaver.
 */
class PartsTest extends PartsSuite {
  private final InMemoryBroker broker = new InMemoryBroker();

  /** Every part its own registry, and the parts named with the code that the library brings. */
  private Function<String, Registry> registries(List<String> libraryParts) {
    var plain = Start.registries(UUID.randomUUID().toString(), broker);
    return part -> libraryParts.contains(part) ? Library.code(plain.apply(part)) : plain.apply(part);
  }

  @Override
  Running start(Path weave, List<String> libraryParts) throws Exception {
    Server server = new Server(0, Weaver.application(weave, Start.offers(true, null), registries(libraryParts)));
    return new Running() {
      @Override
      public URI uri() {
        return server.uri();
      }

      @Override
      public void close() {
        server.close();
      }
    };
  }

  @Override
  String problem(Path weave) {
    return assertThrows(IllegalArgumentException.class,
        () -> Weaver.application(weave, Start.offers(true, null), registries(List.of("library")))).getMessage();
  }

  @Override
  String problemWithoutCode(Path weave) {
    return assertThrows(IllegalArgumentException.class, () -> Weaver.application(weave, Start.offers(true, null), registries(List.of()))).getMessage();
  }

  @Test
  void everyPartNeedsARegistryOfItsOwn() {
    Path weave = EXAMPLES.resolve("lending/weave.yaml");
    String problem = assertThrows(IllegalArgumentException.class,
        () -> Weaver.application(weave, Start.registry("one-for-all", broker))).getMessage();
    assertTrue(problem.contains("part 'library' has no registry of its own"), problem);
  }

  @Test
  void theSignInAndThePagesBelongToTheWhole() {
    Path weave = EXAMPLES.resolve("lending/weave.yaml");
    var plain = registries(List.of("library"));
    var invented = new InventedPersons(Map.of("Sam", Set.of()));
    String signIn = assertThrows(IllegalArgumentException.class, () -> Weaver.application(weave,
        part -> part.equals("desk") ? plain.apply(part).signIn(invented) : plain.apply(part))).getMessage();
    assertTrue(signIn.contains("a sign-in belongs to the whole application and not to a part"), signIn);
    String pages = assertThrows(IllegalArgumentException.class, () -> Weaver.application(weave,
        part -> part.equals("desk") ? plain.apply(part).with(UiPages.aspect()) : plain.apply(part))).getMessage();
    assertTrue(pages.contains("the pages belong to the whole application and not to a part"), pages);
  }

  @Test
  void theCheckReachesIntoEveryPart() {
    Path weave = EXAMPLES.resolve("lending/weave.yaml");
    assertDoesNotThrow(() -> Weaver.check(weave, registries(List.of("library"))));
    String problem = assertThrows(IllegalArgumentException.class,
        () -> Weaver.check(weave, Start.registries("check", broker))).getMessage();
    assertTrue(problem.contains("library") && problem.contains("hook 'atMostFourWeeks' is not registered"), problem);
  }
}
