package cloud.debraighter.hexagon.examples;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The slim applications do the same on PostgreSQL. */
@EnabledIfEnvironmentVariable(named = Postgres.ADDRESS, matches = "jdbc:postgresql:.+")
class SpringPostgresTest extends SpringSlimTest {
  @Override
  String address() {
    return Postgres.schema();
  }
}
