package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The properties of an item that not everybody sees. Whoever does not see one neither reads nor writes it, nor finds items by it. */
final class Seen {
  private Seen() {}

  /** What does not fit the contract, without the name of the resource. */
  static List<String> problems(Map<String, Admitted> seen, boolean http, Contract.Entry entry, Resource.Delegates delegates, String state) {
    if (seen.isEmpty()) return List.of();
    if (!delegates.driven().equals(Registry.SQL) || !delegates.usecase().equals(Registry.CRUD)) {
      return List.of("it needs the use case '" + Registry.CRUD + "' and the driven adapter '" + Registry.SQL + "'");
    }
    if (!http) return List.of("only messages reach the items, and no person sees them");
    Set<String> required = new TreeSet<>();
    entry.schema().path("required").forEach(name -> required.add(name.asText()));
    List<String> problems = new ArrayList<>();
    for (String property : seen.keySet()) {
      if (!entry.properties().containsKey(property)) problems.add("'" + property + "' is no property of the item");
      else if (property.equals("id")) problems.add("'id' names the item itself");
      else if (property.equals(state)) problems.add("'" + property + "' is the state of the item");
      else if (required.contains(property)) problems.add("'" + property + "' is required in the contract, but not everybody gets it");
    }
    return problems;
  }

  /** The properties that the person does not see, in the order of their names. */
  static Set<String> unseen(Map<String, Admitted> seen, Person person) {
    if (seen.isEmpty()) return Set.of();
    Set<String> unseen = new TreeSet<>(seen.keySet());
    unseen.removeIf(property -> seen.get(property).includes(person));
    return unseen;
  }

  static ObjectNode without(ObjectNode item, Set<String> unseen) {
    return item == null || unseen.isEmpty() ? item : item.deepCopy().without(unseen);
  }

  /** An item that somebody writes says nothing of what this person does not see, also not that it is empty. */
  static ObjectNode checkWritten(ObjectNode item, Set<String> unseen, Person person) {
    unseen.stream().filter(item::has).findFirst().ifPresent(property -> refuse(property, person));
    return item;
  }

  /** Nobody finds or sorts items by what this person does not see, since the order would tell it. */
  static ObjectNode checkAsked(ObjectNode parameters, Set<String> unseen, Person person) {
    JsonNode sort = parameters.path(SearchParameters.SORT);
    String sorted = sort.isTextual() ? SearchParameters.sortProperty(sort.textValue()) : null;
    unseen.stream()
        .filter(property -> property.equals(sorted) || !SearchParameters.isKnown(property) && parameters.has(property))
        .findFirst().ifPresent(property -> refuse(property, person));
    return parameters;
  }

  private static void refuse(String property, Person person) {
    if (person == null) throw new Problem(401, "Sign in first");
    String message = "needs a role that " + person.name() + " does not have";
    throw new Problem(403, "'" + property + "' " + message, List.of(new Problem.Error(property, message)));
  }
}
