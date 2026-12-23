package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.generator.Generator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static cloud.debraighter.hexagon.examples.RuleExampleData.RENEWAL;
import static org.junit.jupiter.api.Assertions.*;

class BindingExamplesTest {
  @TempDir Path directory;

  @Test
  void independentStartupExamplesCatchTypeCorrectSourceAndOutputSwaps() throws Exception {
    for (String name : List.of("openapi.yaml", "rules.yaml", "compositions.yaml")) {
      Files.copy(RENEWAL.resolve(name), directory.resolve(name));
    }
    String proposal = "{months: 60, score: 70, overdueDays: 30, years: 5, listCents: 10000, costCents: 7500, signed: true}";
    String weave = Files.readString(RENEWAL.resolve("weave.yaml")).replace("operation: Renew", "operation: Amend") + """
            checks:
              - proposed: %s
                stored: {months: 60, priceCapCents: 10000}
                allowed: true
                outputs: {agreedNetCents: 9000, priceCapCents: 9000, discountPct: 10, decision: Accept, activated: true}
              - proposed: %s
                stored: {months: 48, priceCapCents: 10000}
                allowed: false
        """.formatted(proposal, proposal).indent(4);
    Path path = Files.writeString(directory.resolve("weave.yaml"), weave);
    var declarations = Declarations.read(path);
    assertTrue(declarations.problems().isEmpty(), declarations.problems().toString());
    for (String invalid : List.of(
        weave.replace("previousMonths: stored.months", "previousMonths: proposed.months"),
        weave.replace("priceCapCents: assessment.quote.netCents", "priceCapCents: previousCapCents"))) {
      Files.writeString(path, invalid);
      var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(path,
          RenewalApplication.registry("jdbc:h2:mem:invalid-startup-example")));
      assertTrue(error.getMessage().contains("example"), error::getMessage);
      for (boolean slim : List.of(true, false)) {
        Path target = directory.resolve(slim ? "slim" : "readable");
        assertThrows(IllegalArgumentException.class, () ->
            Generator.generate(slim, path, "org.example.invalid", target));
        assertFalse(Files.exists(target));
      }
    }
  }
}
