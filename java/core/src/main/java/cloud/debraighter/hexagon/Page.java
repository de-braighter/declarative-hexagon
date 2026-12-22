package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/** The output of a list: one page of items, and how many items there are on all pages. */
public record Page(List<ObjectNode> items, long total) {}
