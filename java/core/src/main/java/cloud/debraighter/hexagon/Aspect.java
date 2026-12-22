package cloud.debraighter.hexagon;

/**
 * One piece that can be used alone or together with others, such as REST, CRUD or an SQL store. It
 * gives its delegates their names. An application takes the aspects it needs, and its own code is
 * registered the same way.
 */
@FunctionalInterface
public interface Aspect {
  void register(Registry registry);
}
