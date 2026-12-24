package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Another way into the application, beside HTTP for programs and the page for people. A door speaks a
 * protocol of its own. What it lets somebody do goes through {@link Calls} and nowhere else, so the contract,
 * the roles and the rules hold there too.
 */
public interface Door {
  /**
   * One operation that the application offers to the outside.
   *
   * @param path the path of the resource as the outside knows it, with the place of the part it belongs to
   */
  record Offer(String path, Resource resource, Operation<?, ?> operation) {}

  /**
   * What comes of a call.
   *
   * @param item the item, or null for a list, for a deletion, or if the operation answers none
   * @param items the page of a list, or null
   * @param total how many items there are, or null if the contract does not count them
   * @param version the version of an item that was read, or null if the store keeps none
   */
  record Outcome(ObjectNode item, ArrayNode items, Long total, String version) {}

  /** The application as a door sees it. */
  interface Calls {
    /** All of it, always in the same order. What the application hides is not among them. */
    List<Offer> offers();

    /**
     * In whose name the sender of a request acts, or null. A cookie does not count, because the page of
     * somebody else could make a browser send it.
     */
    Person person(SignIn.Request request);

    /** The provider that gives a program the token of a person, or null. See {@link SignIn#issuer}. */
    String issuer();

    /** Where the outside reaches the application, or null if only this machine does. */
    URI address();

    /**
     * Does one call for a person. Throws a {@link Problem} if the contract, a role, the state or a rule says no.
     *
     * @param id of the item, or null if the operation is on none
     * @param input the parameters of a list, the item to create or to store, the input of an action, or null
     * @param version the version of the item that the caller has seen, or null
     * @param person who acts, or null for nobody
     */
    Outcome call(Offer offer, String id, ObjectNode input, String version, Person person);
  }

  /** @param body as far as it is allowed to be long */
  record Request(SignIn.Request head, byte[] body) {}

  /** @param body null if there is none */
  record Answer(int status, String contentType, Map<String, String> headers, byte[] body) {}

  /** The paths at which this door stands. No resource, part or page may have them. */
  Set<String> paths();

  Answer answer(Request request, Calls calls) throws IOException;
}
