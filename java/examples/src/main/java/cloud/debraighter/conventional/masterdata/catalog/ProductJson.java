package cloud.debraighter.conventional.masterdata.catalog;

import cloud.debraighter.conventional.library.HttpUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Products as JSON, for the controller and for the events. */
final class ProductJson {
  private ProductJson() {}

  static ObjectNode toJson(Product product) {
    ObjectNode json = HttpUtil.JSON.createObjectNode();
    json.put("id", product.id());
    json.put("name", product.name());
    if (product.sku() != null) json.put("sku", product.sku());
    return json;
  }
}
