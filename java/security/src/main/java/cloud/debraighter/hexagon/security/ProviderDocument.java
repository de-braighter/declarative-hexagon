package cloud.debraighter.hexagon.security;

import com.nimbusds.common.contenttype.ContentType;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.oauth2.sdk.GeneralException;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.http.HTTPResponse;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the provider says of itself, as far as the sign-in needs it. Only these members are read, each by its
 * type, and every other member is left alone, so the Node.js build can read the document the same way. The
 * document is read as strict JSON, as Nimbus reads a token: a member twice or a sign after the object refuses it.
 *
 * @param endSession absent if the provider names none
 * @param signatures absent if the provider does not say
 * @param methods how it lets an application prove itself at its token endpoint; absent if it does not say
 * @param namesItself whether it names itself in the answer that brings the person back
 */
record ProviderDocument(String issuer, URI authorization, URI token, URI keys, URI endSession,
    List<String> signatures, List<String> methods, boolean namesItself) {
  private static final int OK = 200;

  /** Reads the document at the address that Nimbus's OIDCProviderMetadata.resolveURL names. */
  static ProviderDocument read(String expected, int timeout) throws IOException, GeneralException {
    var address = OIDCProviderMetadata.resolveURL(new Issuer(expected));
    HTTPRequest request = new HTTPRequest(HTTPRequest.Method.GET, address);
    request.setConnectTimeout(timeout);
    request.setReadTimeout(timeout);
    HTTPResponse response = request.send();
    if (response.getStatusCode() != OK) {
      throw new IOException("Couldn't download OpenID Provider metadata from " + address + ": Status code "
          + response.getStatusCode());
    }
    response.ensureEntityContentType(ContentType.APPLICATION_JSON, "json");
    Map<String, Object> members;
    try {
      members = JSONObjectUtils.parse(response.getBody());
    } catch (java.text.ParseException e) {
      throw new ParseException(e.getMessage(), e);
    }
    // Gson answers the text null with no object at all.
    if (members == null) throw new ParseException("Invalid JSON object");
    String named = issuerOf(members);
    if (!named.equals(expected)) throw new GeneralException("The returned issuer doesn't match the expected: " + named);
    return new ProviderDocument(named, uri(members, "authorization_endpoint"), uri(members, "token_endpoint"),
        uri(members, "jwks_uri"), uri(members, "end_session_endpoint"),
        texts(members, "id_token_signing_alg_values_supported"), texts(members, "token_endpoint_auth_methods_supported"),
        flag(members, "authorization_response_iss_parameter_supported"));
  }

  private static String issuerOf(Map<String, Object> members) throws ParseException {
    if (!members.containsKey("issuer")) throw new ParseException("Missing JSON object member with key issuer");
    if (members.get("issuer") == null) throw new ParseException("JSON object member with key issuer has null value");
    return text(members, "issuer");
  }

  /** Null where the member is absent or null. */
  private static String text(Map<String, Object> members, String key) throws ParseException {
    Object value = members.get(key);
    if (value == null || value instanceof String) return (String) value;
    throw unexpected(key);
  }

  /** Null where the member is absent or null, or where the text is no address: then it is no address of https. */
  private static URI uri(Map<String, Object> members, String key) throws ParseException {
    String value = text(members, key);
    try {
      return value == null ? null : new URI(value);
    } catch (URISyntaxException e) {
      return null;
    }
  }

  /** Null where the member is absent or null. An entry of null is left out. */
  private static List<String> texts(Map<String, Object> members, String key) throws ParseException {
    Object value = members.get(key);
    if (value == null) return null;
    if (!(value instanceof List<?> items)) throw unexpected(key);
    List<String> texts = new ArrayList<>();
    for (Object item : items) {
      if (item != null && !(item instanceof String)) {
        throw new ParseException("JSON object member with key " + key + " is not an array of strings");
      }
      if (item != null) texts.add((String) item);
    }
    return List.copyOf(texts);
  }

  private static boolean flag(Map<String, Object> members, String key) throws ParseException {
    Object value = members.get(key);
    if (value == null) return false;
    if (value instanceof Boolean yes) return yes;
    throw unexpected(key);
  }

  private static ParseException unexpected(String key) {
    return new ParseException("Unexpected type of JSON object member with key " + key);
  }
}
