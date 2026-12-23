package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;

/** The authoritative stored item and its opaque write precondition, read together. */
public record StoredSnapshot(ObjectNode item, String revision) {
  public StoredSnapshot {
    item = Objects.requireNonNull(item, "stored item").deepCopy();
  }

  @Override
  public ObjectNode item() {
    return item.deepCopy();
  }

  /** The snapshot port of a storage adapter that supports conditional updates. */
  public interface Reader {
    /** Null means the requested row does not exist. */
    StoredSnapshot snapshot(String id);
  }
}
