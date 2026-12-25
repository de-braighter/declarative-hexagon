package cloud.debraighter.hexagon.examples;

import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;

/**
 * The shared cases of the stores of chunks: a versioned source and the checkpoints of a run, on H2 and on
 * PostgreSQL, each case in a database of its own. Node answers them too, on PostgreSQL. With
 * -Dconformance.write=true the answers are written from H2, for a person to review before they are committed.
 */
class ChunkStoreCasesTest {
  static final Path CASES = Path.of("../../conformance/chunk-store");
  private static final ObjectWriter PRETTY = JSON.writerWithDefaultPrettyPrinter();

  @Test
  void theStoresOnH2AnswerTheSharedCases() throws Exception {
    ArrayNode answers = answersOn(ChunkStoreCasesTest::h2);
    Path file = CASES.resolve("answers.json");
    if (Boolean.getBoolean("conformance.write")) {
      Files.writeString(file, PRETTY.writeValueAsString(answers) + "\n");
      return;
    }
    compare(answers);
  }

  @Test
  @EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = "jdbc:postgresql:.+")
  void theStoresOnPostgresAnswerTheSharedCases() throws Exception {
    compare(answersOn(ChunkStoreCasesTest::postgres));
  }

  static void compare(ArrayNode answers) throws Exception {
    JsonNode expected = JSON.readTree(CASES.resolve("answers.json").toFile());
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile()).required("cases");
    for (int position = 0; position < answers.size(); position++) {
      assertEquals(expected.path(position), answers.path(position), cases.path(position).path("name").asText());
    }
    assertEquals(expected.size(), answers.size());
  }

  private static ArrayNode answersOn(Supplier<DataSource> databases) throws Exception {
    ArrayNode answers = JsonNodeFactory.instance.arrayNode();
    for (JsonNode testCase : JSON.readTree(CASES.resolve("cases.json").toFile()).required("cases")) {
      answers.add(JsonNodeFactory.instance.objectNode().put("name", testCase.required("name").asText())
          .set("steps", ChunkStoreCases.answersOf(databases.get(), testCase)));
    }
    // Read back as text, so a number compares by its value, not by the node type the answer was built with.
    return (ArrayNode) JSON.readTree(PRETTY.writeValueAsString(answers));
  }

  private static DataSource h2() {
    var database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    return database;
  }

  private static DataSource postgres() {
    var database = new PGSimpleDataSource();
    database.setURL(Postgres.schema());
    return database;
  }
}
