package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The tests of the library. The contracts give all of them but one: the business rule is not in a
 * contract, so it has a test of its own.
 */
abstract class LibrarySuite extends ContractSuite {
  @Override
  Path weave() {
    return Path.of("../../example/library/weave.yaml");
  }

  @Test
  void aLoanRunsForAtMostFourWeeks() throws Exception {
    assertEquals(201, http.send("POST", "/loans", "{\"bookId\":\"b\",\"memberId\":\"m\",\"days\":28}").status());
    assertEquals(422, http.send("POST", "/loans", "{\"bookId\":\"b\",\"memberId\":\"m\",\"days\":29}").status());
  }
}
