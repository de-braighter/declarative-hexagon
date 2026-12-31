package cloud.debraighter.hexagon;

import java.util.Map;

/**
 * Where the items of a resource are kept.
 *
 * @param columns the column of every property
 * @param types the type of every property in the contract
 */
public record ItemTable(String table, Map<String, String> columns, Map<String, String> types) {}
