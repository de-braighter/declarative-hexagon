package cloud.debraighter.hexagon.security;

import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Refuses a signed token that is not written plainly, before its keys are read. Nimbus would take some of these
 * tokens and the Node.js build's jose others, each by rules of its own; both builds refuse them all, so they answer
 * every token alike.
 */
final class PlainTokens {
  /** A part as base64url writes it: no padding, no sign of the other alphabet, nothing else. */
  private static final Pattern PLAIN_PART = Pattern.compile("[A-Za-z0-9_-]*");
  /** Members of a header that no provider needs in a signed token, refused whatever their value. */
  private static final List<String> SPECIAL_MEMBERS = List.of("crit", "b64", "enc", "jwk", "x5c", "jku", "x5u");

  private PlainTokens() {}

  /** The token, if it is written plainly: each part in base64url, a header that is a JSON object without a special member. */
  static String plainHeader(String token) throws ParseException {
    String[] parts = token.split("\\.", -1);
    for (String part : parts) if (!PLAIN_PART.matcher(part).matches()) throw new ParseException("A part of the token is not written in base64url", 0);
    String header = new com.nimbusds.jose.util.Base64URL(parts[0]).decodeToString();
    if (!header.stripLeading().startsWith("{")) throw new ParseException("The header of the token is not plain", 0);
    Map<String, Object> members = JSONObjectUtils.parse(header);
    if (members == null || SPECIAL_MEMBERS.stream().anyMatch(members::containsKey)) throw new ParseException("The header of the token is not plain", 0);
    return token;
  }

  /** Refuses an audience that lists a null, which Nimbus would pass over and jose refuse. */
  static void refuseNullAudience(SignedJWT token) throws ParseException {
    Map<String, Object> claims;
    try {
      claims = JSONObjectUtils.parse(token.getPayload().toString());
    } catch (ParseException e) {
      // Nimbus refuses such a payload itself.
      return;
    }
    if (claims != null && claims.get("aud") instanceof List<?> audience && audience.contains(null)) {
      throw new ParseException("The audience of the token holds a null", 0);
    }
  }
}
