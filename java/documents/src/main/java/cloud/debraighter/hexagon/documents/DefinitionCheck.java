package cloud.debraighter.hexagon.documents;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Judges a definition when it is stored, before any data is there: against the core, against the shape of its data,
 * and by building it from data that is made of the shape. A trial is no proof: it finds what data of the shape
 * shows, not what every value does.
 */
final class DefinitionCheck {
  static final String SHOWN = "with every block shown: ";
  static final String LEAST = "for data that holds only what it must: ";
  /** The keys of a block under which further blocks stand. */
  private static final List<String> KEYS_OF_BLOCKS = List.of("body", "row", "first", "rest");
  private static final List<String> KEYS_OF_BODIES = List.of("body", "header", "footer");

  private DefinitionCheck() {}

  static void check(Object definition, Object shape, Object theme, Function<String, byte[]> images) {
    Values.refuseTooDeep(shape, "shape");
    DataShape known = DataShape.read(shape, "shape");
    if (!known.isObject()) throw new IllegalArgumentException("shape: the data of a document is an object of members");
    Documents.judge(definition, theme, known);
    // Data cannot be made of an open shape, so nothing is built on trial then.
    if (!known.isCertain()) return;
    Map<String, Object> full = known.sample(true);
    Documents.model(definition, full, theme, images);
    tryOut(SHOWN, () -> Documents.model(unconditional(definition), full, unconditional(theme), images));
    tryOut(LEAST, () -> Documents.model(definition, known.sample(false), theme, images));
  }

  /** Runs a trial, and says in what it refuses which trial it was. */
  static void tryOut(String what, Runnable build) {
    try {
      build.run();
    } catch (RuntimeException e) {
      // Whatever a trial fails with, also a loader of images, is a refusal of that trial.
      throw new IllegalArgumentException(what + e.getMessage(), e);
    }
  }

  /** A definition or a theme with every {@code if} of its body, its header and its footer left out. */
  static Object unconditional(Object entries) {
    if (!(entries instanceof Map<?, ?> map)) return entries;
    Map<Object, Object> copy = new LinkedHashMap<>();
    map.forEach((key, member) -> {
      if ("theme".equals(key) && member instanceof Map) copy.put(key, unconditional(member));
      else copy.put(key, KEYS_OF_BODIES.contains(key) ? shownAlways(member) : member);
    });
    return copy;
  }

  /** A part of a definition without its conditions, so that a block which the tried data does not reach is built too. */
  private static Object shownAlways(Object part) {
    if (part instanceof List<?> list) return list.stream().map(DefinitionCheck::shownAlways).toList();
    if (!(part instanceof Map<?, ?> map)) return part;
    Map<Object, Object> copy = new LinkedHashMap<>();
    map.forEach((key, member) -> {
      if (!"if".equals(key)) copy.put(key, KEYS_OF_BLOCKS.contains(key) ? shownAlways(member) : member);
    });
    return copy;
  }
}
