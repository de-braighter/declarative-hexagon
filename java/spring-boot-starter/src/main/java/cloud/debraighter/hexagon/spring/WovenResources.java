package cloud.debraighter.hexagon.spring;

import cloud.debraighter.hexagon.Weaver;
import java.util.Map;

/** The woven resources by path. Inject it to call the use cases from code of your own. */
public record WovenResources(Map<String, Weaver.Woven> byPath) {}
