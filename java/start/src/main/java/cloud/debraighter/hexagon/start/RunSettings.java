package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Today;
import cloud.debraighter.hexagon.nats.NatsAddress;
import cloud.debraighter.hexagon.security.Provider;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * What the environment says about a package that runs in it.
 *
 * @param healthPort where the application says how it is, or null if the environment does not ask for it
 * @param listen local for this machine only, or all for every address of it
 * @param publicAddress where people reach the application, or null
 * @param maxRequestBytes how many bytes a request may hold, or null if the environment does not say it
 * @param start the variables of the database, of the broker and of the sign-in, as {@link Database}, {@link NatsAddress} and
 *     {@link Provider} read them
 */
public record RunSettings(int port, Integer healthPort, String listen, String publicAddress, int stopSeconds,
    Integer maxRequestBytes, Map<String, String> start) {
  static final String ALL = "all";
  private static final String LOCAL = "local";
  static final String JSON = "json";
  static final String LOG_FORMAT = "LOG_FORMAT";
  private static final String PUBLIC_ADDRESS = "PUBLIC_ADDRESS";
  private static final String DATABASE_URL = "DATABASE_URL";
  private static final String BROKER_URL = "BROKER_URL";
  private static final String SIGN_IN_ADDRESS = "SIGN_IN_ADDRESS";
  private static final String SIGN_IN = "SIGN_IN_";
  /** The variables whose value may lie in a file, which the variable with the ending names. */
  private static final List<String> SECRETS = List.of("DATABASE_PASSWORD", "BROKER_PASSWORD", "SIGN_IN_SECRET");
  private static final String FILE_ENDING = "_FILE";
  private static final List<String> START_VARIABLES = List.of(DATABASE_URL, "DATABASE_USER", "DATABASE_PASSWORD",
      BROKER_URL, "BROKER_USER", "BROKER_PASSWORD",
      "SIGN_IN_ISSUER", "SIGN_IN_CLIENT", "SIGN_IN_SECRET", "SIGN_IN_ROLES", SIGN_IN_ADDRESS,
      "SIGN_IN_PROGRAMS", Today.TIME_ZONE);
  private static final int DEFAULT_PORT = 8080;
  private static final int HIGHEST_PORT = 65_535;
  private static final int DEFAULT_STOP_SECONDS = 20;
  private static final int MOST_STOP_SECONDS = 3600;
  /** 256 MiB. A request lies in memory as a whole, and neither build holds a text of any length. */
  private static final int MOST_REQUEST_BYTES = 268_435_456;

  /**
   * @param problems gets everything that is wrong with the variables
   * @return null if anything is
   */
  public static RunSettings of(Map<String, String> environment, List<String> problems) {
    int before = problems.size();
    Integer port = number(environment, "PORT", HIGHEST_PORT, problems);
    Integer healthPort = number(environment, "HEALTH_PORT", HIGHEST_PORT, problems);
    String listen = word(environment, "LISTEN", List.of(LOCAL, ALL), problems);
    Integer stopSeconds = number(environment, "STOP_SECONDS", MOST_STOP_SECONDS, problems);
    Integer maxRequestBytes = number(environment, "MAX_REQUEST_BYTES", MOST_REQUEST_BYTES, problems);
    word(environment, LOG_FORMAT, List.of("text", JSON), problems);
    Map<String, String> start = startVariables(environment, problems);
    String publicAddress = publicAddress(environment, start, problems);
    // The sign-in knows the application by its public address, so nobody has to write it twice.
    if (publicAddress != null && signsIn(start)) start.put(SIGN_IN_ADDRESS, publicAddress);
    if (ALL.equals(listen)) reachedFromOutside(start, publicAddress, problems);
    refusal(() -> Provider.of(start), problems);
    refusal(() -> Database.of(start, signsIn(start)).understood(), problems);
    refusal(() -> NatsAddress.of(start), problems);
    refusal(() -> Today.of(start), problems);
    if (!start.getOrDefault(BROKER_URL, "").isEmpty() && forgetful(start)) {
      problems.add(BROKER_URL + " needs a " + DATABASE_URL + " that keeps the data, since the messages are kept beside it");
    }
    return problems.size() > before ? null : new RunSettings(port == null ? DEFAULT_PORT : port, healthPort,
        listen == null ? LOCAL : listen, publicAddress, stopSeconds == null ? DEFAULT_STOP_SECONDS : stopSeconds,
        maxRequestBytes, start);
  }

  /** The variables that look like one of the start and are none, so somebody may have misspelled them. */
  static List<String> unknown(Map<String, String> environment) {
    return environment.keySet().stream().filter(name -> Stream.of("DATABASE_", "BROKER_", SIGN_IN).anyMatch(name::startsWith))
        .filter(name -> !START_VARIABLES.contains(name) && SECRETS.stream().noneMatch(secret -> name.equals(secret + FILE_ENDING)))
        .sorted().toList();
  }

  private static Integer number(Map<String, String> environment, String name, int most, List<String> problems) {
    String text = environment.get(name);
    if (text == null) return null;
    if (text.matches("\\d{1,9}") && Integer.parseInt(text) <= most) return Integer.valueOf(text);
    problems.add(name + " must be a whole number from 0 to " + most);
    return null;
  }

  private static String word(Map<String, String> environment, String name, List<String> words, List<String> problems) {
    String text = environment.get(name);
    if (text == null || words.contains(text)) return text;
    problems.add(name + " must be " + String.join(" or ", words));
    return null;
  }

  private static Map<String, String> startVariables(Map<String, String> environment, List<String> problems) {
    Map<String, String> start = new TreeMap<>();
    START_VARIABLES.stream().filter(environment::containsKey).forEach(name -> start.put(name, environment.get(name)));
    for (String name : SECRETS) {
      String variable = name + FILE_ENDING;
      String file = environment.get(variable);
      if (file == null) continue;
      if (environment.containsKey(name)) {
        problems.add(name + " and " + variable + " are both set, and only one can count");
        continue;
      }
      try {
        // An editor ends the last line, and the end of a line belongs to no secret.
        start.put(name, Files.readString(Path.of(file)).replaceFirst("\\r?\\n\\z", ""));
      } catch (IOException | InvalidPathException e) {
        problems.add(variable + " names a file that cannot be read");
      }
    }
    return start;
  }

  /** The one public address, under its own name or under that of the sign-in, which came first. */
  private static String publicAddress(Map<String, String> environment, Map<String, String> start, List<String> problems) {
    String address = environment.get(PUBLIC_ADDRESS);
    String signInAddress = start.get(SIGN_IN_ADDRESS);
    if (address == null) return signInAddress;
    if (signInAddress != null && !address.equals(signInAddress)) {
      problems.add(PUBLIC_ADDRESS + " and " + SIGN_IN_ADDRESS + " name different addresses");
    }
    if (!withoutPath(address)) problems.add(PUBLIC_ADDRESS + " must be an address without a path, such as https://shop.example");
    return address;
  }

  private static boolean withoutPath(String address) {
    try {
      URI uri = new URI(address);
      return uri.getHost() != null && uri.getUserInfo() == null && List.of("http", "https").contains(uri.getScheme())
          && address.equals(uri.getScheme() + "://" + uri.getAuthority()) && !address.contains("%");
    } catch (URISyntaxException e) {
      return false;
    }
  }

  /** Whoever is reached from outside must know its name, and must say so if the data may be lost. */
  private static void reachedFromOutside(Map<String, String> start, String publicAddress, List<String> problems) {
    if (publicAddress == null) problems.add("LISTEN=all needs " + PUBLIC_ADDRESS);
    if (start.getOrDefault(DATABASE_URL, "").isEmpty()) {
      problems.add("LISTEN=all needs " + DATABASE_URL + ". Write " + DATABASE_URL + "=memory if the data may be lost");
    }
  }

  /** Whether the data lives in memory. An address with a mistake is a problem of its own. */
  private static boolean forgetful(Map<String, String> start) {
    try {
      return !Database.of(start, false).lasts();
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static boolean signsIn(Map<String, String> start) {
    return start.keySet().stream().anyMatch(name -> name.startsWith(SIGN_IN));
  }

  /** What the start would refuse, found before anything has started. */
  private static void refusal(Runnable read, List<String> problems) {
    try {
      read.run();
    } catch (IllegalArgumentException e) {
      problems.add(e.getMessage());
    }
  }
}
