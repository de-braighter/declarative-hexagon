package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.start.Database;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.postgresql.Driver;
import org.postgresql.jdbc.SslMode;
import org.postgresql.util.PSQLException;

/** The shared cases of conformance/sql/addresses.json, which the Node.js build reads too. */
class DatabaseAddressCasesTest {
  private static final Path CASES = Path.of("..", "..", "conformance", "sql", "addresses.json");

  @TestFactory
  Stream<DynamicTest> theEnvironmentNamesTheDatabaseOfEachCase() throws Exception {
    JsonNode cases = new ObjectMapper().readTree(CASES.toFile());
    return StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> assertEquals(testCase.path("answer").asText(), answerOf(testCase))));
  }

  private static String answerOf(JsonNode testCase) {
    Map<String, String> environment = new TreeMap<>();
    testCase.path("environment").properties().forEach(entry -> environment.put(entry.getKey(), entry.getValue().asText()));
    try {
      Database database = Database.of(environment, testCase.path("signsIn").asBoolean(false));
      String address = database.address();
      if (address.startsWith("jdbc:h2:mem:")) return "memory";
      return address.startsWith("jdbc:h2:file:") ? "file" : postgresqlOf(database);
    } catch (IllegalArgumentException refusal) {
      return "refused: " + refusal.getMessage();
    }
  }

  /** What the driver connects to, as it reads the address; Database refuses at the start what it cannot read. */
  private static String postgresqlOf(Database database) {
    Properties settings = Driver.parseURL(database.address(), new Properties());
    if (settings == null) {
      return "refused: DATABASE_URL is no address that the driver of PostgreSQL understands. It looks like jdbc:postgresql://host/name";
    }
    try {
      return "postgresql host=" + settings.getProperty("PGHOST") + " port=" + settings.getProperty("PGPORT")
          + " database=" + settings.getProperty("PGDBNAME") + " schema=" + settings.getProperty("currentSchema", "-")
          + " tls=" + SslMode.of(settings).value
          + " user=" + (database.user() != null ? database.user() : settings.getProperty("user", "-"));
    } catch (PSQLException refusal) {
      return "refused: " + refusal.getMessage();
    }
  }
}
