package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.start.Database;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The environment names the database, and an oversight there must not cost any data. */
class DatabaseTest {
  @Test
  void withoutASettingTheDataLivesInMemory() {
    assertEquals("memory", Database.of(Map.of(), false).toString());
    assertEquals("memory", Database.of(Map.of("DATABASE_URL", "memory"), true).toString());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      jdbc:mysql://host/geheim            | false | must start with jdbc:h2:file:
      postgres://me:geheim@host/data      | false | must start with jdbc:h2:file:
      jdbc:postgresql://me:geheim@host/d  | false | must not hold a user
      jdbc:h2:file:./geheim;WRITE_DELAY=9 | false | without settings
                                          | false | DATABASE_URL is missing
                                          | true  | nothing says where their data goes
      """)
  void aMistakeIsNamedWithoutTheAddress(String address, boolean signIn, String expected) {
    Map<String, String> environment = new HashMap<>();
    if (address != null) environment.put("DATABASE_URL", address);
    if (!signIn) environment.put("DATABASE_PASSWORD", "geheim");
    String message = assertThrows(IllegalArgumentException.class, () -> Database.of(environment, signIn)).getMessage();
    assertTrue(message.contains(expected), message);
    assertFalse(message.contains("geheim"), message);
  }

  @Test
  void neitherAddressNorPasswordIsWritten() {
    Database database = Database.of(Map.of("DATABASE_URL", "jdbc:postgresql://host/geheim", "DATABASE_USER", "geheim",
        "DATABASE_PASSWORD", "geheim"), true);
    assertEquals("PostgreSQL", database.toString());
  }
}
