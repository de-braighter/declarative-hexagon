package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.function.Function;

/**
 * A form beside JSON in which a caller may ask for one item of a resource, such as a page of HTML.
 *
 * @param mediaType what a caller names in Accept, in small letters and without a parameter
 * @param written the item as it is sent in this form
 */
public record DocumentForm(String mediaType, Function<ObjectNode, Written> written) {
  /**
   * One item as it is sent.
   *
   * @param contentType the media type with its parameters
   * @param headers what the answer says beside its type
   */
  public record Written(String contentType, Map<String, String> headers, byte[] content) {}
}
