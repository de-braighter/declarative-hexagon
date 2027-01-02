package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A form beside JSON in which a caller may ask for one item of a resource, such as a page of HTML.
 *
 * @param mediaType what a caller names in Accept, in small letters and without a parameter
 * @param fits whether an item has this form
 * @param written the item as it is sent in this form
 */
public record DocumentForm(String mediaType, Predicate<ObjectNode> fits, Function<ObjectNode, Written> written) {
  /** A form that every item has. */
  public DocumentForm(String mediaType, Function<ObjectNode, Written> written) {
    this(mediaType, item -> true, written);
  }

  /**
   * One item as it is sent.
   *
   * @param contentType the media type with its parameters
   * @param headers what the answer says beside its type
   */
  public record Written(String contentType, Map<String, String> headers, byte[] content) {}
}
