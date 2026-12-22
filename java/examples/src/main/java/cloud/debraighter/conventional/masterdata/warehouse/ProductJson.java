package cloud.debraighter.conventional.masterdata.warehouse;

import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;

/** Products as JSON, for the controller and for the events. */
final class ProductJson {
  private static final Set<String> FIELDS = Set.of("id", "name", "sku");

  private ProductJson() {}

  /** Reads the product that the catalog announces. It has to keep the contract of that message. */
  static Product fromMessage(ObjectNode json) {
    json.fieldNames().forEachRemaining(field -> {
      if (!FIELDS.contains(field)) throw new IllegalArgumentException("Unknown field '" + field + "'");
    });
    JsonNode id = json.get("id");
    if (id == null || !id.isTextual()) throw new IllegalArgumentException("'id' is required and must be a string");
    JsonNode name = json.get("name");
    if (name == null || !name.isTextual() || name.asText().isEmpty()) {
      throw new IllegalArgumentException("'name' is required and must be a non-empty string");
    }
    JsonNode sku = json.get("sku");
    if (sku != null && !sku.isTextual()) throw new IllegalArgumentException("'sku' must be a string");
    return new Product(id.asText(), name.asText(), sku == null ? null : sku.asText());
  }

  static ObjectNode toJson(Product product) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", product.id());
    json.put("name", product.name());
    if (product.sku() != null) json.put("sku", product.sku());
    return json;
  }
}
