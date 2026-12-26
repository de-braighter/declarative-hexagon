package cloud.debraighter.hexagon;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handwritten code before or after the work of a part. It reads and changes the call, or throws a
 * {@link Problem} to end it.
 */
@FunctionalInterface
public interface Hook<I, O> {
  void apply(Call<I, O> call);

  /**
   * The three parts of ports and adapters, whatever the technology. A hook at DRIVEN is deprecated: a store only keeps
   * items, so a rule of the domain belongs into the use case.
   */
  public enum Layer { DRIVING, USECASE, DRIVEN }

  /** Around the work of the part, which is called apply. */
  enum Phase { BEFORE, AFTER }

  /**
   * A step that can be overridden. There is one before and one after every operation in every
   * layer, and the default of each of them is to do nothing.
   */
  record Point(Layer layer, Phase phase, Operation<?, ?> operation) {
    /** Not a step, but an extension of the default query, see {@link QueryHook}. */
    public static final String QUERY = "driven.query";

    /** For example usecase.beforeCreate. */
    String key() {
      return layer.name().toLowerCase() + "." + phase.name().toLowerCase() + operation.name;
    }

    private static final Pattern KEY = Pattern.compile("(driving|usecase|driven)\\.(before|after)([A-Z][A-Za-z0-9]*)");

    public static Optional<Point> parse(String key) {
      Matcher matcher = KEY.matcher(key);
      if (!matcher.matches()) return Optional.empty();
      return Optional.of(new Point(
          Layer.valueOf(matcher.group(1).toUpperCase()),
          Phase.valueOf(matcher.group(2).toUpperCase()),
          Operation.named(matcher.group(3))));
    }
  }
}
