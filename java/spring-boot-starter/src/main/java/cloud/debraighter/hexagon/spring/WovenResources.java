package cloud.debraighter.hexagon.spring;

import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import java.util.Map;
import java.util.Set;

/**
 * The woven resources by path. Inject it to call the use cases from code of your own. Such a
 * call passes no check of roles: that happens where a request comes in.
 *
 * @param files the files served beside them by path
 * @param signIn who knows the person behind a request, or null
 * @param hidden the calls the weave file hides from the outside
 */
public record WovenResources(Map<String, Weaver.Woven> byPath, Map<String, Pages.File> files, SignIn signIn, Set<String> hidden) {
  /** Resources of which none is hidden. */
  public WovenResources(Map<String, Weaver.Woven> byPath, Map<String, Pages.File> files, SignIn signIn) {
    this(byPath, files, signIn, Set.of());
  }
}
