package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** The input of a list: the search parameters of the contract by name. */
public record Query(ObjectNode parameters) {}
