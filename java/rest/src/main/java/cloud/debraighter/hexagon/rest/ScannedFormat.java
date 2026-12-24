package cloud.debraighter.hexagon.rest;

import com.networknt.schema.ExecutionContext;
import com.networknt.schema.Format;
import java.util.function.Predicate;

/**
 * A format of networknt 1.5.9 under its own name, message and description, judged by a scan of the text instead of
 * networknt's pattern, so a problem reads as before.
 */
record ScannedFormat(String name, String messageKey, String description, Predicate<String> test) implements Format {
  @Override
  public String getName() {
    return name;
  }

  @Override
  public String getMessageKey() {
    return messageKey;
  }

  @Override
  public String getErrorMessageDescription() {
    return description;
  }

  @Override
  public boolean matches(ExecutionContext executionContext, String value) {
    return test.test(value);
  }
}
