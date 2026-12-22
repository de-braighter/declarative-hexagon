package cloud.debraighter.spring.readable.shop.articles;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** A query that the contract alone does not explain: maxPrice is not a property. */
@Component
class ArticleQuery implements PriceLimit {
  @Override
  public void apply(ArticleSearch search, List<String> conditions, Map<String, Object> parameters) {
    if (search.maxPrice() == null) return;
    conditions.add("\"price\" = :maxPrice or \"price\" < :maxPrice");
    parameters.put("maxPrice", search.maxPrice());
  }
}
