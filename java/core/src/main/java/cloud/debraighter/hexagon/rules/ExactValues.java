package cloud.debraighter.hexagon.rules;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Canonical checkpoint encoding of exact rule values without Java object serialization. */
public final class ExactValues {
  private ExactValues() {}

  public static String encode(Object value) {
    try {
      var bytes = new ByteArrayOutputStream();
      try (var out = new DataOutputStream(bytes)) {
        out.writeByte(1);
        writeValue(out, Kernel.value(value));
      }
      return Base64.getEncoder().encodeToString(bytes.toByteArray());
    } catch (IOException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public static Object decode(String encoded) {
    try (var in = new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(encoded)))) {
      check(in.readUnsignedByte() == 1, "unknown checkpoint encoding");
      Object result = readValue(in, 0);
      check(in.available() == 0, "trailing checkpoint data");
      // Only the text that encode writes is read, as Node reads it: no lenient base64 and no number outside lowest terms.
      check(encode(result).equals(encoded), "noncanonical checkpoint data");
      return result;
    } catch (IOException error) {
      throw new IllegalArgumentException("invalid checkpoint data", error);
    }
  }

  @SuppressWarnings("unchecked")
  public static Map<String, Object> decodeMap(String encoded) {
    Object value = decode(encoded);
    check(value instanceof Map<?, ?>, "expected checkpoint record");
    return (Map<String, Object>) value;
  }

  private static void writeValue(DataOutputStream out, Object value) throws IOException {
    switch (value) {
      case null -> out.writeByte(0);
      case Boolean flag -> out.writeByte(flag ? 2 : 1);
      case Kernel.Rational rational -> {
        out.writeByte(3);
        writeText(out, rational.numerator().toString());
        writeText(out, rational.denominator().toString());
      }
      case String text -> {
        out.writeByte(4);
        writeText(out, text);
      }
      case List<?> items -> {
        out.writeByte(5);
        out.writeInt(items.size());
        for (Object item : items) writeValue(out, item);
      }
      case Map<?, ?> fields -> {
        out.writeByte(6);
        out.writeInt(fields.size());
        for (String key : fields.keySet().stream().map(String.class::cast).sorted().toList()) {
          writeText(out, key);
          writeValue(out, fields.get(key));
        }
      }
      default -> throw new IllegalArgumentException("unsupported checkpoint value");
    }
  }

  /** The lists and records that a checkpoint may nest, its own record counted; Jackson reads JSON to the same depth. */
  static final int MAX_CHECKPOINT_NESTING = 1_000;

  // A sign and the most digits of a number (BOUNDS.md, W1). A longer text is refused before it is read, since a
  // crafted text of many digits would otherwise cost the reduction of the rational before the bound refuses it.
  private static final int MAX_INTEGER_TEXT = Kernel.MAX_NUMBER_DIGITS + 1;

  private static BigInteger integer(String text) {
    check(text.length() <= MAX_INTEGER_TEXT, "number beyond " + Kernel.MAX_NUMBER_DIGITS + " digits");
    return new BigInteger(text);
  }

  // `enclosing` counts the lists and records around the value, so a deep text is refused instead of overflowing the stack.
  private static Object readValue(DataInputStream in, int enclosing) throws IOException {
    int tag = in.readUnsignedByte();
    check((tag != 5 && tag != 6) || enclosing < MAX_CHECKPOINT_NESTING, "checkpoint nested too deep");
    return switch (tag) {
      case 0 -> null;
      case 1 -> false;
      case 2 -> true;
      case 3 -> new Kernel.Rational(integer(readText(in)), integer(readText(in)));
      case 4 -> readText(in);
      case 5 -> {
        int count = readCount(in);
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < count; i++) items.add(readValue(in, enclosing + 1));
        yield Collections.unmodifiableList(items);
      }
      case 6 -> {
        int count = readCount(in);
        Map<String, Object> fields = new LinkedHashMap<>();
        String previous = null;
        for (int i = 0; i < count; i++) {
          String key = readText(in);
          check(!fields.containsKey(key), "duplicate checkpoint member");
          check(previous == null || previous.compareTo(key) < 0, "noncanonical checkpoint member order");
          fields.put(key, readValue(in, enclosing + 1));
          previous = key;
        }
        yield Collections.unmodifiableMap(fields);
      }
      default -> throw new IllegalArgumentException("unknown checkpoint value");
    };
  }

  private static int readCount(DataInputStream in) throws IOException {
    int count = in.readInt();
    check(count >= 0 && count <= in.available(), "invalid checkpoint length");
    return count;
  }

  // UTF-16 code units keep even isolated surrogates exactly, which matters for JsonLogic-style strings.
  private static void writeText(DataOutputStream out, String text) throws IOException {
    out.writeInt(text.length());
    for (int i = 0; i < text.length(); i++) out.writeChar(text.charAt(i));
  }

  private static String readText(DataInputStream in) throws IOException {
    int count = readCount(in);
    check(count <= in.available() / 2, "invalid checkpoint string length");
    var text = new StringBuilder(count);
    for (int i = 0; i < count; i++) text.append(in.readChar());
    return text.toString();
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }
}
