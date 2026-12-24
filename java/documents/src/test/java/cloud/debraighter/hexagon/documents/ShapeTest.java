package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A definition is checked against what a contract says the data holds, without data. */
class ShapeTest {
  private static final Shape LINE = Shape.of(Map.of("text", Shape.VALUE, "amount", Shape.VALUE));
  private static final Shape INVOICE = Shape.of(Map.of("number", Shape.VALUE, "total", Shape.VALUE,
      "customer", Shape.of(Map.of("name", Shape.VALUE)), "lines", Shape.listOf(LINE, true), "anything", Shape.OPEN));

  private static Map<String, Object> definition(Object... body) {
    return Map.of("title", "Invoice {number}", "body", List.of(body));
  }

  private static String mistakeOf(Object... body) {
    return assertThrows(IllegalArgumentException.class, () -> Documents.check(definition(body), INVOICE)).getMessage();
  }

  @Test
  void aDefinitionOfKnownPathsFits() {
    assertDoesNotThrow(() -> Documents.check(definition("{customer.name}", Map.of("fields", Map.of("Total", "total | money")),
        Map.of("table", "lines", "columns", Map.of("Text", "text", "Amount", "amount | money"), "totals", Map.of("Amount", "total")),
        Map.of("each", "lines", "body", List.of("{text}")), Map.of("fields", Map.of("Open", "anything.below.it"))), INVOICE));
  }

  @Test
  void aColumnReadsARowAndWhatLiesAroundItAndATotalReadsTheItemAlone() {
    assertDoesNotThrow(() -> Documents.check(definition(Map.of("table", "lines", "columns", Map.of("Of", "number"))), INVOICE));
    assertEquals("body[1]: \"price\" is not in the shape of the data",
        mistakeOf(Map.of("table", "lines", "columns", Map.of("Price", "price"))));
    assertEquals("body[1]: \"text\" is not in the shape of the data",
        mistakeOf(Map.of("table", "lines", "columns", Map.of("Text", "text"), "totals", Map.of("Text", "text"))));
  }

  @Test
  void aPathBelowAValueAndAListThatIsNoneAreMistakes() {
    assertEquals("body[1]: \"number.year\" is not in the shape of the data", mistakeOf("{number.year}"));
    assertEquals("body[1]: \"customer\" is not a list in the shape of the data", mistakeOf(Map.of("each", "customer", "body", List.of("x"))));
  }

  /** JavaScript moves a key that is a whole number before the others, so the reference meets the mistakes in that order. */
  @Test
  void aKeyThatIsAWholeNumberIsReadBeforeTheOthersAsTheReferenceReadsIt() {
    Map<String, Object> shape = new java.util.LinkedHashMap<>();
    shape.put("b", "worse");
    shape.put("10", "bad");
    shape.put("9", "bad");
    shape.put("01", "bad");
    assertEquals(List.of("9", "10", "b", "01"), List.copyOf(((Map<?, ?>) Values.ordered(shape)).keySet()));
    String mistake = assertThrows(IllegalArgumentException.class, () -> Documents.check(definition("x"), shape, null, null)).getMessage();
    assertEquals("shape.9: expected text, number, boolean, day, each with ? where the data may hold none, an object of members, [row] or any", mistake);
  }

  /** A text of opening brackets alone was read once per bracket, so a long one stalled the store of a definition. */
  @Test
  void aTextOfManyOpeningBracketsIsReadInATimeThatGrowsWithItsLength() {
    String brackets = "{".repeat(200_000);
    Map<String, Object> definition = Map.of("title", brackets, "body", List.of(brackets, Map.of("fields", List.of("{name} " + brackets))), "header", "*" + brackets + "*");
    org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(5), () -> {
      Documents.check(definition, Map.of("name", "text"), null, null);
      assertEquals(brackets, Documents.model(definition, Map.of("name", "N"), null, null).get("title"));
    });
  }
}
