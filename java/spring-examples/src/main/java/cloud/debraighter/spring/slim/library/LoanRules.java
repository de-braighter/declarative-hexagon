package cloud.debraighter.spring.slim.library;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Registry;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

/** The business rule of the library. It is all the handwritten code there is. */
@Component
class LoanRules implements Aspect {
  @Override
  public void register(Registry registry) {
    registry.hook("atMostFourWeeks", ObjectNode.class, ObjectNode.class, LoanRules::atMostFourWeeks);
  }

  private static void atMostFourWeeks(Call<ObjectNode, ObjectNode> call) {
    if (call.input().path("days").asLong() > 28) {
      throw Problem.ruleViolated("A loan runs for at most 28 days");
    }
  }
}
