package cloud.debraighter.hexagon;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;

/**
 * Reads JSON whose texts have any length. Jackson refuses a text of more than 20 million signs, although whoever runs the
 * application may allow larger requests. How much is read is decided before Jackson reads it.
 */
public final class LongTexts {
  private LongTexts() {}

  public static JsonFactory factory() {
    return JsonFactory.builder()
        .streamReadConstraints(StreamReadConstraints.builder().maxStringLength(Integer.MAX_VALUE).build()).build();
  }
}
