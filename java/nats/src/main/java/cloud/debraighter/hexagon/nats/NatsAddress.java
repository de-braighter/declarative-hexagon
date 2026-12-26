package cloud.debraighter.hexagon.nats;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Where the broker is and who the application is for it. No message repeats the password.
 *
 * @param servers those of one cluster
 * @param user or null
 * @param password or null
 */
public record NatsAddress(List<String> servers, String user, String password) {
  private static final String ADDRESS = "BROKER_URL";
  private static final String USER = "BROKER_USER";
  private static final String PASSWORD = "BROKER_PASSWORD";
  private static final String HOST = "(?:[A-Za-z0-9._-]+|\\[[0-9A-Fa-f:]+])(?::\\d{1,5})?";
  /** One server, or those of one cluster with commas between them, all of them encrypted or none. */
  private static final Pattern SERVERS = Pattern.compile("(nats|tls)://" + HOST + "(?:,\\1://" + HOST + ")*");

  /** The broker that the environment names, or null if it names none. An incomplete one is a mistake. */
  public static NatsAddress of(Map<String, String> environment) {
    String address = environment.getOrDefault(ADDRESS, "");
    String user = environment.get(USER);
    String password = environment.get(PASSWORD);
    if (address.isEmpty()) {
      if (user != null || password != null) {
        throw new IllegalArgumentException("There are settings for a broker, but " + ADDRESS + " is missing");
      }
      return null;
    }
    if (!SERVERS.matcher(address).matches()) {
      throw new IllegalArgumentException(ADDRESS + " must be an address such as nats://broker.example:4222, or tls:// where it"
          + " is encrypted, without a user and a path");
    }
    if ((user == null) != (password == null)) throw new IllegalArgumentException(USER + " and " + PASSWORD + " belong together");
    return new NatsAddress(List.of(address.split(",")), user, password);
  }

  /** Keeps the password out of every log. */
  @Override
  public String toString() {
    return "NATS";
  }
}
