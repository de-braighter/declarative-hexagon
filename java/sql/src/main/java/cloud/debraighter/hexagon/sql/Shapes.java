package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Nested;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a contract says inside each column of a list or an object, by table.column. The newer version records it, so
 * that an older one can tell whether a list it rewrites as a whole would lose what only the newer one keeps inside
 * it (#100). A reference is followed, so a change elsewhere in the contract does not count.
 */
final class Shapes {
  private Shapes() {}

  static Map<String, String> of(List<Resource> resources) {
    Map<String, String> shapes = new TreeMap<>();
    for (Resource resource : resources) {
      resource.properties().forEach((property, schema) -> {
        if (Nested.is(Resource.type(schema))) {
          String place = resource.table() + "." + resource.columns().get(property);
          String shape = Migrations.fingerprint(inlined(schema, resource.schema(), new HashSet<>()).toString());
          // Two resources that share a column each say something about it.
          shapes.merge(place, shape, (one, other) -> Migrations.fingerprint(one + " " + other));
        }
      });
    }
    return shapes;
  }

  /** The schema with each reference replaced by what it leads to, except one that leads back into itself. */
  private static JsonNode inlined(JsonNode schema, JsonNode root, Set<String> following) {
    String reference = schema.path("$ref").asText();
    if (reference.startsWith("#/") && !following.contains(reference)) {
      Set<String> deeper = new HashSet<>(following);
      deeper.add(reference);
      return inlined(root.at(reference.substring(1)), root, deeper);
    }
    if (schema.isObject()) {
      ObjectNode copy = ((ObjectNode) schema).objectNode();
      schema.properties().forEach(member -> copy.set(member.getKey(), inlined(member.getValue(), root, following)));
      return copy;
    }
    if (schema.isArray()) {
      ArrayNode copy = ((ArrayNode) schema).arrayNode();
      schema.forEach(item -> copy.add(inlined(item, root, following)));
      return copy;
    }
    return schema;
  }
}
