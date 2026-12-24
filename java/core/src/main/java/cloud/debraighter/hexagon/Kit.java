package cloud.debraighter.hexagon;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Puts an application and a catalogue together: it proposes the weave file of a place where the
 * application runs. The file wraps the application and fills every open place for which the catalogue
 * has exactly one thing to choose. For the rest it says what there is to decide.
 */
public final class Kit {
  private Kit() {}

  /**
   * @param weave the text of the proposed weave file
   * @param questions what is left to decide, one for each place the proposal does not fill
   */
  public record Proposal(String weave, List<String> questions) {}

  /**
   * @param application the weave file of the application
   * @param folder where the proposed file will be, so that it can name the application from there
   */
  public static Proposal propose(Path application, Path folder, Catalogue catalogue) throws IOException {
    Description description = Weaver.describe(application);
    Path file = application.toAbsolutePath().normalize();
    String name = name(file);
    String use = folder.toAbsolutePath().normalize().relativize(file).toString().replace('\\', '/');
    StringBuilder weave = new StringBuilder("# Proposed from the open places of the application and from what the catalogue offers.\n")
        .append("parts:\n  ").append(name).append(": { use: ").append(use).append(" }\n");
    List<String> set = new ArrayList<>();
    List<String> questions = new ArrayList<>();
    for (String open : description.open()) {
      String contract = Description.contract(open);
      boolean shared = open.equals(Description.HTTP) || open.equals(Description.BROKER);
      String place = shared ? open : name + "." + open;
      if (!Description.CONTRACTS.contains(contract)) {
        questions.add(place + ": the application asks for a part here. Choose an application that keeps its contract");
        continue;
      }
      Map<String, List<String>> offering = catalogue.offering(contract);
      List<String> ready = offering.entrySet().stream().filter(offer -> offer.getValue().isEmpty()).map(Map.Entry::getKey).toList();
      if (ready.size() == 1) {
        set.add("  " + place + ": " + ready.getFirst());
      } else if (ready.size() > 1) {
        set.add("  # " + place + ": choose one of " + ready);
        questions.add(place + ": the catalogue has several for a " + contract + ", choose one of " + ready);
      } else if (offering.isEmpty()) {
        set.add("  # " + place + ": nothing in the catalogue");
        questions.add(place + ": the catalogue has nothing for a " + contract);
      } else {
        set.add("  # " + place + ": wrap one of " + offering.keySet() + " and fill what it leaves open");
        offering.forEach((offer, missing) -> questions.add(place + ": " + offer + " is not ready, " + String.join(", ", missing)));
      }
    }
    if (!set.isEmpty()) weave.append("\nset:\n").append(String.join("\n", set)).append("\n");
    return new Proposal(weave.toString(), questions);
  }

  /** The folder of the application, as far as it can name a part. */
  private static String name(Path file) {
    Path folder = file.getParent() == null ? null : file.getParent().getFileName();
    String name = folder == null ? "" : folder.toString().toLowerCase().replaceAll("[^a-z0-9-]", "-").replaceAll("^[^a-z]+", "");
    return name.isEmpty() ? "application" : name;
  }
}
