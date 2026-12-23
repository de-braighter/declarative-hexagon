package cloud.debraighter.hexagon.spring;

import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Weaver;
import java.util.Map;

/**
 * The woven resources by path. Inject it to call the use cases from code of your own.
 *
 * @param files the files served beside them by path
 */
public record WovenResources(Map<String, Weaver.Woven> byPath, Map<String, Pages.File> files) {}
