package cloud.debraighter.hexagon.generator;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import javax.lang.model.SourceVersion;

/** How names from the declarations look in Java. */
final class Names {
  private Names() {}

  /** desk.book-returned becomes DeskBookReturned. */
  static String type(String name) {
    return Arrays.stream(name.split("[^A-Za-z0-9]+")).filter(part -> !part.isEmpty())
        .map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1)).collect(Collectors.joining());
  }

  static String variable(String name) {
    String type = type(name);
    String variable = Character.toLowerCase(type.charAt(0)) + type.substring(1);
    return SourceVersion.isKeyword(variable) ? variable + "Item" : variable;
  }

  /** A type name, with a suffix if the generated code already needs the name for something else. */
  static String type(String name, String suffix) {
    String type = type(name);
    return Source.knows(type) || type.equals("Page") || type.equals("MessageBroker") || type.equals("Kernel") || type.equals("RuleOutput")
        || type.equals("ExactValues")
        || type.equals("DecisionArchive") || type.equals("JsonLogicProvider")
        || javaLang(type) ? type + suffix : type;
  }

  /** The names of fields and local variables in the generated code. */
  private static final Set<String> TAKEN = Set.of("broker", "conditions", "existing", "from", "id", "items", "jdbc",
      "message", "number", "order", "page", "parameters", "repository", "row", "search", "sender", "service", "sql",
      "total", "updated", "validator", "violations", "snapshot", "approved", "checkApproval");

  /** A variable name, with a suffix if it is taken. */
  static String variable(String name, String suffix) {
    String variable = variable(name);
    return TAKEN.contains(variable) ? variable + suffix : variable;
  }

  private static boolean javaLang(String type) {
    try {
      Class.forName("java.lang." + type, false, Names.class.getClassLoader());
      return true;
    } catch (ClassNotFoundException | LinkageError e) {
      return false;
    }
  }

  static boolean valid(String name) {
    return SourceVersion.isIdentifier(name) && !SourceVersion.isKeyword(name);
  }

  /** Text from the declarations that cannot end the comment it is written into. */
  static String comment(String text) {
    return text.replace("*/", "* /").replace('\\', '/').replaceAll("\\R", " ");
  }

  /** in-progress becomes IN_PROGRESS. */
  static String constant(String name) {
    return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").replaceAll("[^A-Za-z0-9]+", "_").toUpperCase();
  }

  static String string(String text) {
    String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    StringBuilder literal = new StringBuilder("\"");
    // A surrogate and a control unit are written as Unicode escapes, so a lone surrogate survives the UTF-8 source
    // file (finding F3) and javac reads back the same code units; other text stays readable, umlauts too.
    escaped.chars().forEach(unit -> literal.append(isPlain(unit) ? Character.toString(unit) : "\\u%04X".formatted(unit)));
    return literal.append('"').toString();
  }

  private static boolean isPlain(int unit) {
    return !Character.isSurrogate((char) unit) && !Character.isISOControl(unit) && unit != 0x2028 && unit != 0x2029;
  }
}
