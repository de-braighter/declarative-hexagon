package cloud.debraighter.hexagon.security;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the browser of a person goes at the provider, to sign in or to leave: an endpoint of the provider with
 * the parameters of this application, in a fixed order. A parameter that the endpoint itself holds stays as
 * written, unless this application sets one of its name. The Node.js build writes the same address; Nimbus would
 * order the parameters by the buckets of a HashMap.
 */
final class ProviderAddress {
  private ProviderAddress() {
  }

  /** @param fields the parameters of this application, in the order they are written */
  static URI of(URI endpoint, Map<String, String> fields) {
    String written = endpoint.toString();
    int end = written.length();
    for (char sign : new char[] {'?', '#'}) {
      if (written.indexOf(sign) >= 0) end = Math.min(end, written.indexOf(sign));
    }
    List<String> parts = new ArrayList<>();
    String query = endpoint.getRawQuery();
    if (query != null) {
      for (String part : query.split("&")) {
        if (!part.isEmpty() && !fields.containsKey(nameOf(part))) parts.add(part);
      }
    }
    fields.forEach((name, value) -> parts.add(encoded(name) + "=" + encoded(value)));
    return URI.create(written.substring(0, end) + "?" + String.join("&", parts));
  }

  /** The parameters of a sign-in by the authorization code flow with PKCE. */
  static Map<String, String> signIn(String client, URI callback, String state, String nonce, String challenge) {
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("response_type", "code");
    fields.put("client_id", client);
    fields.put("redirect_uri", callback.toString());
    fields.put("scope", "openid profile");
    fields.put("state", state);
    fields.put("nonce", nonce);
    fields.put("code_challenge", challenge);
    fields.put("code_challenge_method", "S256");
    return fields;
  }

  /** The parameters of leaving: the provider sends the person back to the start page of this application. */
  static Map<String, String> leave(String client, URI back) {
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("client_id", client);
    fields.put("post_logout_redirect_uri", back.toString());
    return fields;
  }

  /** The name of a parameter, decoded; a name that cannot be decoded is kept as written. */
  private static String nameOf(String part) {
    String name = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
    try {
      return URLDecoder.decode(name, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return name;
    }
  }

  private static String encoded(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }
}
