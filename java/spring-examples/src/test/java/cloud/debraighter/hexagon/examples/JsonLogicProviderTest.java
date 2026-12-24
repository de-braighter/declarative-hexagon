package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.JsonLogicProvider;
import cloud.debraighter.hexagon.rules.Kernel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static cloud.debraighter.hexagon.examples.RuleExampleData.RENEWAL;
import static org.junit.jupiter.api.Assertions.*;

class JsonLogicProviderTest {
  private static final Kernel.Type BOOLEAN = Kernel.Type.scalar(Kernel.Kind.BOOLEAN);
  private static final Kernel.Type STRING = Kernel.Type.scalar(Kernel.Kind.STRING);
  private static final Kernel.Type NUMBER = Kernel.Type.scalar(Kernel.Kind.NUMBER);
  private static final Kernel.Type INTEGER = Kernel.Type.scalar(Kernel.Kind.INTEGER);

  @Test
  void manualPrefixIsAnExplicitBooleanFact() throws Exception {
    var provider = JsonLogicProvider.load(RENEWAL.resolve("manual.json"), Map.of("code", STRING), BOOLEAN);
    assertEquals(true, provider.run(Map.of("code", "MAN-004")));
    assertEquals(false, provider.run(Map.of("code", "AUTO-004")));
    assertEquals(false, provider.run(Map.of("code", "MAN")));
    assertThrows(IllegalArgumentException.class, () -> provider.run(Map.of()));
    assertThrows(IllegalArgumentException.class, () -> provider.run(Map.of("code", 4)));
    assertThrows(IllegalArgumentException.class, () -> provider.run(Map.of("code", "MAN-004", "forged", true)));
  }

  @Test
  void rejectsMalformedUnknownOrImpureOperationsAtLoad() {
    for (String document : List.of(
        "{\"var\":\"code\",\"var\":\"other\"}",
        "{\"if\":[false,{\"custom\":[]},true]}",
        "{\"substr\":[\"MAN-004\"]}",
        "{\"log\":[\"private\"]}",
        "{\"var\":\"code\"} true",
        "{'var':'code'}",
        "{\"var\":}",
        "{\"+\":[9007199254740993,1]}")) {
      assertThrows(IllegalArgumentException.class,
          () -> new JsonLogicProvider(document, Map.of("code", STRING), BOOLEAN), document);
    }
  }

  @Test
  void valuesCrossTheExplicitJsonLogicNumericBoundary() {
    var calculation = new JsonLogicProvider("{\"*\":[{\"var\":\"amount\"},10]}", Map.of("amount", NUMBER), NUMBER);
    assertEquals(Kernel.number("1"), calculation.run(Map.of("amount", Kernel.number("0.1"))));
    assertThrows(IllegalArgumentException.class,
        () -> calculation.run(Map.of("amount", new Kernel.Rational(java.math.BigInteger.ONE, java.math.BigInteger.valueOf(3)))));
    assertThrows(IllegalArgumentException.class,
        () -> calculation.run(Map.of("amount", Kernel.number("9007199254740993"))));

    // JsonLogic uses its own number semantics, including finite fractional results.
    var division = new JsonLogicProvider("{\"/\":[1,3]}", Map.of(), NUMBER);
    assertEquals(Kernel.number("0.3333333333333333"), division.run(Map.of()));
    var integer = new JsonLogicProvider("{\"/\":[1,3]}", Map.of(), INTEGER);
    assertThrows(IllegalArgumentException.class, () -> integer.run(Map.of()));
    for (String document : List.of("{\"/\":[1,0]}", "{\"/\":[-1,0]}", "{\"/\":[0,0]}")) {
      var nonFinite = new JsonLogicProvider(document, Map.of(), NUMBER);
      var error = assertThrows(IllegalArgumentException.class, () -> nonFinite.run(Map.of()));
      assertEquals("JsonLogic result must be finite", error.getMessage());
    }
    var overflow = new JsonLogicProvider("{\"+\":[9007199254740991,1]}", Map.of(), INTEGER);
    assertThrows(IllegalArgumentException.class, () -> overflow.run(Map.of()));
    for (String document : List.of("{\"cat\":[null]}", "{\"substr\":[\"ab\",5]}", "{\"substr\":[\"abc\",-9,1]}",
        "{\"*\":[[],1]}", "{\"merge\":[1]}")) {
      var failing = new JsonLogicProvider(document, Map.of(), STRING);
      var error = assertThrows(IllegalArgumentException.class, () -> failing.run(Map.of()), document);
      assertEquals(document.contains("merge") ? "JsonLogic result must be a scalar" : "JsonLogic evaluation failed", error.getMessage());
    }
    var wrongType = new JsonLogicProvider("{\"var\":\"code\"}", Map.of("code", STRING), BOOLEAN);
    assertThrows(IllegalArgumentException.class, () -> wrongType.run(Map.of("code", "MAN-004")));
  }
}
