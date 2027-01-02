package cloud.debraighter.hexagon;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * Who may see something.
 *
 * @param everybody whether everybody may who is signed in
 * @param roles the roles of which one is enough
 */
public record Admitted(boolean everybody, List<String> roles) {
  public static final Admitted NOBODY = new Admitted(false, List.of());

  /** As the weave file says it: true for everybody, a role, or a list of roles. */
  @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
  static Admitted of(JsonNode value) {
    if (value.isBoolean() && value.booleanValue()) return new Admitted(true, List.of());
    List<String> roles = new ArrayList<>();
    if (value.isArray()) value.forEach(role -> roles.add(role.asText()));
    else if (!value.isNull()) roles.add(value.asText());
    return new Admitted(false, List.copyOf(roles));
  }

  /** @param person null if nobody is signed in, and nobody is not admitted */
  public boolean includes(Person person) {
    return person != null && (everybody || roles.stream().anyMatch(person::has));
  }

  /** As the model writes it, such as {@code [LEAD]}. */
  public String description() {
    return everybody ? "everybody" : roles.toString();
  }
}
