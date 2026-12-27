package cloud.debraighter.hexagon.security;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where persons sign in, and how this application is known there. All of it belongs to the place where
 * the application runs, so it comes from the environment and never from the files of the application.
 *
 * @param issuer the address of the provider, as it calls itself
 * @param client the name of this application at the provider
 * @param secret what proves that a request comes from this application
 * @param roles the claim of the ID token that holds the roles, for example {@code realm_access.roles}
 * @param address where people reach this application, for example {@code https://expenses.example}
 * @param programs the roles of each program that may act in its own name, by its name at the provider
 */
public record Provider(URI issuer, String client, String secret, String roles, URI address, Map<String, Set<String>> programs) {
  private static final String ISSUER = "SIGN_IN_ISSUER";
  private static final String ADDRESS = "SIGN_IN_ADDRESS";

  public Provider {
    encrypted(ISSUER, issuer);
    encrypted(ADDRESS, address);
    if (!address.toString().equals(address.getScheme() + "://" + address.getAuthority()) || address.getUserInfo() != null) {
      throw new IllegalArgumentException(ADDRESS + " must be an address without a path, such as https://expenses.example");
    }
    programs = Map.copyOf(programs);
  }

  /** A provider at which persons alone sign in. */
  public Provider(URI issuer, String client, String secret, String roles, URI address) {
    this(issuer, client, secret, roles, address, Map.of());
  }

  /** Null if the environment names no provider. An incomplete one is a mistake. */
  public static Provider of(Map<String, String> environment) {
    if (environment.keySet().stream().noneMatch(name -> name.startsWith("SIGN_IN_"))) return null;
    List<String> missing = new ArrayList<>();
    for (String name : List.of(ISSUER, "SIGN_IN_CLIENT", "SIGN_IN_SECRET", "SIGN_IN_ROLES", ADDRESS)) {
      if (environment.getOrDefault(name, "").isBlank()) missing.add(name);
    }
    if (!missing.isEmpty()) throw new IllegalArgumentException("The sign-in needs " + String.join(", ", missing));
    return new Provider(uri(ISSUER, environment.get(ISSUER)), environment.get("SIGN_IN_CLIENT"),
        environment.get("SIGN_IN_SECRET"), environment.get("SIGN_IN_ROLES"), uri(ADDRESS, environment.get(ADDRESS)),
        Programs.of(environment.getOrDefault(Programs.VARIABLE, "")));
  }

  /** The words of java.net.URI's refusal name an index that the Node.js build would have to count alike. */
  private static URI uri(String name, String text) {
    try {
      return new URI(text);
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException(name + " is no address: " + text, e);
    }
  }

  boolean encrypted() {
    return address.getScheme().equals("https");
  }

  /** Without encryption, whoever listens could take over a session. On this machine nobody does. */
  static void encrypted(String name, URI address) {
    boolean local = address != null && "http".equals(address.getScheme()) && address.getHost() != null
        && address.getHost().matches("localhost|127\\.0\\.0\\.1|\\[::1]");
    if (address == null || address.getHost() == null || !local && !"https".equals(address.getScheme())) {
      throw new IllegalArgumentException(name + " must start with https://, or with http://localhost to try it");
    }
  }

  /** Keeps the secret out of every log. */
  @Override
  public String toString() {
    return client + " at " + issuer;
  }
}
