package cloud.debraighter.hexagon.security;

import cloud.debraighter.hexagon.Failures;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.SignIn;
import com.nimbusds.common.contenttype.ContentType;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jose.util.Resource;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.GeneralException;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.auth.ClientAuthentication;
import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.auth.ClientSecretPost;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.http.HTTPResponse;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallenge;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.openid.connect.sdk.AuthenticationErrorResponse;
import com.nimbusds.openid.connect.sdk.AuthenticationResponse;
import com.nimbusds.openid.connect.sdk.AuthenticationResponseParser;
import com.nimbusds.openid.connect.sdk.Nonce;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponse;
import com.nimbusds.openid.connect.sdk.claims.IDTokenClaimsSet;
import com.nimbusds.openid.connect.sdk.validators.IDTokenValidator;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minidev.json.JSONObject;

/**
 * Signs persons in at a provider of OpenID Connect, by the authorization code flow with PKCE. The browser
 * only ever gets the number of a session, and no token.
 */
public final class OpenIdSignIn implements SignIn {
  private static final String CALLBACK = IN + "/callback";
  private static final int TIMEOUT = 5_000;
  private static final int MAX_KEYS = 1 << 20;
  /** Only signatures that the provider alone can make. With HS256 this application could make them too. */
  private static final Set<JWSAlgorithm> SIGNATURES = Set.of(JWSAlgorithm.RS256, JWSAlgorithm.RS384,
      JWSAlgorithm.RS512, JWSAlgorithm.PS256, JWSAlgorithm.PS384, JWSAlgorithm.PS512, JWSAlgorithm.ES256, JWSAlgorithm.ES384,
      JWSAlgorithm.ES512);
  private static final int MAX_USED = 10_000;
  private static final int MAX_SESSIONS = 100_000;
  private static final Duration TO_SIGN_IN = Duration.ofMinutes(10);
  private static final Duration A_DAY_OF_WORK = Duration.ofHours(10);
  private static final Duration A_BREAK = Duration.ofHours(1);

  /** What has to be known again when the person comes back from the provider. The browser keeps it, sealed. */
  private record Started(State state, Nonce nonce, CodeVerifier verifier, String back) {
    String text() {
      return String.join("\n", state.getValue(), nonce.getValue(), verifier.getValue(), back);
    }

    static Started of(String text) {
      if (text == null) return null;
      String[] parts = text.split("\n");
      return new Started(new State(parts[0]), new Nonce(parts[1]), new CodeVerifier(parts[2]), parts[3]);
    }
  }

  /** The person as the provider has described it at the sign-in. */
  private record Known(String id, String name, Set<String> roles) implements Person {
    @Override
    public boolean has(String role) {
      return roles.contains(role);
    }
  }

  private final Provider provider;
  private final ProviderDocument metadata;
  private final ClientAuthentication authentication;
  private final IDTokenValidator validator;
  private final AccessTokens tokens;
  private volatile boolean keysAreKnown;
  private final Sealed started;
  /** The states of the persons who have come back. The browser could send the same answer again. */
  private final Store<Boolean> used;
  private final Store<Known> sessions;
  private final URI callback;
  private final String startCookie;
  private final String sessionCookie;

  /** Asks the provider how it works, so a wrong address is found at the start. */
  public OpenIdSignIn(Provider provider) throws IOException {
    this(provider, Clock.systemUTC());
  }

  OpenIdSignIn(Provider provider, Clock clock) throws IOException {
    this.provider = provider;
    try {
      metadata = ProviderDocument.read(provider.issuer().toString(), TIMEOUT);
    } catch (GeneralException | IOException e) {
      throw new IOException("The provider " + provider.issuer() + " does not answer as one of OpenID Connect: " + e.getMessage(), e);
    }
    try {
      Provider.encrypted("its authorization_endpoint", metadata.authorization());
      Provider.encrypted("its token_endpoint", metadata.token());
      Provider.encrypted("its jwks_uri", metadata.keys());
      if (metadata.endSession() != null) {
        Provider.encrypted("its end_session_endpoint", metadata.endSession());
      }
    } catch (IllegalArgumentException e) {
      throw new IOException("The provider " + provider.issuer() + " cannot be used: " + e.getMessage(), e);
    }
    Set<JWSAlgorithm> offered = new HashSet<>(SIGNATURES);
    if (metadata.signatures() != null) offered.removeIf(signature -> !metadata.signatures().contains(signature.getName()));
    if (offered.isEmpty()) throw new IOException("The provider " + provider.issuer() + " offers no signature with a key of its own");
    var reader = new DefaultResourceRetriever(TIMEOUT, TIMEOUT, MAX_KEYS);
    var keys = JWKSourceBuilder.<SecurityContext>create(metadata.keys().toURL(), address -> {
      keysAreKnown = false;
      Resource read = reader.retrieveResource(address);
      keysAreKnown = true;
      return read;
    }).build();
    tokens = new AccessTokens(metadata.issuer(), SIGNATURES, keys, () -> keysAreKnown, clock, provider.programs().keySet());
    ClientID client = new ClientID(provider.client());
    validator = new IDTokenValidator(new Issuer(metadata.issuer()), client, new StrongKeys(offered, keys), null);
    List<String> methods = metadata.methods();
    Secret secret = new Secret(provider.secret());
    authentication = methods == null || methods.contains(ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue())
        ? new ClientSecretBasic(client, secret) : new ClientSecretPost(client, secret);
    started = new Sealed(clock, TO_SIGN_IN);
    used = new Store<>(clock, TO_SIGN_IN, TO_SIGN_IN, MAX_USED);
    sessions = new Store<>(clock, A_DAY_OF_WORK, A_BREAK, MAX_SESSIONS);
    callback = provider.address().resolve(CALLBACK);
    // A browser takes a cookie with this prefix from this very host only, never from a neighbour.
    String prefix = provider.encrypted() ? "__Host-" : "";
    startCookie = prefix + "sign-in";
    sessionCookie = prefix + "session";
  }

  @Override
  public URI address() {
    return provider.address();
  }

  @Override
  public Set<String> paths() {
    return Set.of(IN, CALLBACK, OUT);
  }

  /**
   * The person of the session, or whoever acts by the access token that a program brings: a person, or the program itself
   * where it is admitted.
   * The token has to be made for the address of the application, so one for the door of agents does not count here.
   */
  @Override
  public Person person(Request request) {
    if (request.bringsToken()) return bearer(request, provider.address().toString());
    return sessions.find(request.cookie(sessionCookie));
  }

  /** The token has to be made for the address that the request goes to, so it counts nowhere else. */
  @Override
  public Person agent(Request request) {
    return bearer(request, provider.address() + request.path());
  }

  @Override
  public String issuer() {
    return metadata.issuer();
  }

  @Override
  public Answer answer(Request request) {
    String method = request.path().equals(OUT) ? "POST" : "GET";
    if (!request.method().equals(method)) return new Answer(405, Map.of("Allow", method), null);
    return switch (request.path()) {
      case IN -> start(request);
      case CALLBACK -> finish(request);
      default -> leave(request);
    };
  }

  private Answer start(Request request) {
    Started mine = new Started(new State(), new Nonce(), new CodeVerifier(), request.back());
    URI there = ProviderAddress.of(metadata.authorization(), ProviderAddress.signIn(provider.client(), callback,
        mine.state().getValue(), mine.nonce().getValue(), CodeChallenge.compute(CodeChallengeMethod.S256, mine.verifier()).getValue()));
    return new Answer(303, Map.of("Location", there.toString(), "Cache-Control", "no-store",
        "Set-Cookie", cookie(startCookie, started.seal(mine.text()), "; Max-Age=" + TO_SIGN_IN.toSeconds())), null);
  }

  /** The person comes back with a code. It is worth something only together with what was remembered here. */
  private Answer finish(Request request) {
    Started mine = Started.of(started.open(request.cookie(startCookie)));
    if (mine == null) return failed(400, "This sign-in has taken too long, or it was started elsewhere.", "unknown start");
    AuthorizationCode code;
    try {
      AuthenticationResponse response = AuthenticationResponseParser.parse(URI.create(callback + "?" + request.query()));
      if (!mine.state().equals(response.getState())) {
        return failed(400, "This sign-in was started elsewhere.", "wrong state");
      }
      if (response.getIssuer() != null ? !response.getIssuer().getValue().equals(metadata.issuer())
          : metadata.namesItself()) {
        return failed(400, "This answer comes from another provider.", "wrong issuer");
      }
      if (response instanceof AuthenticationErrorResponse error) {
        return failed(403, "The provider has not signed you in.", "the provider answered " + error.getErrorObject().getCode());
      }
      code = response.toSuccessResponse().getAuthorizationCode();
    } catch (GeneralException | IllegalArgumentException e) {
      return failed(400, "The answer of the provider cannot be read.", e.getClass().getSimpleName());
    }
    if (code == null) return failed(400, "The answer of the provider cannot be read.", "no code");
    if (!used.keep(mine.state().getValue(), true)) return failed(400, "This sign-in has been used already.", "used state");
    Known person;
    try {
      person = known(code, mine);
    } catch (IOException | GeneralException | BadJOSEException | JOSEException e) {
      return failed(502, "The provider could not confirm who you are.", e.getClass().getSimpleName());
    }
    if (person == null) return failed(502, "The provider could not confirm who you are.", "no token");
    // A new session, so that nobody can have prepared the one that is used from here on.
    sessions.take(request.cookie(sessionCookie));
    return new Answer(303, Map.of("Location", mine.back(), "Cache-Control", "no-store",
        "Set-Cookie", cookie(sessionCookie, sessions.keep(person), "")), null);
  }

  /** Changes the code for an ID token and checks it. Null if the provider refuses. */
  private Known known(AuthorizationCode code, Started mine)
      throws IOException, GeneralException, BadJOSEException, JOSEException {
    HTTPRequest request = new TokenRequest.Builder(metadata.token(), authentication,
        new AuthorizationCodeGrant(code, callback, mine.verifier())).build().toHTTPRequest();
    request.setConnectTimeout(TIMEOUT);
    request.setReadTimeout(TIMEOUT);
    var response = request.send();
    if (!response.indicatesSuccess()) return null;
    var token = OIDCTokenResponse.parse(strictlyRead(response)).getOIDCTokens().getIDToken();
    if (token == null) return null;
    refuseUnplain(token);
    IDTokenClaimsSet claims = validator.validate(token, mine.nonce());
    if (claims.getAuthorizedParty() != null && !claims.getAuthorizedParty().getValue().equals(provider.client())) {
      throw new BadJOSEException("The token was made for another application");
    }
    return known(claims.toJSONObject());
  }

  /** Refuses a signed token that is not written plainly, as {@link PlainTokens} says, before its keys are read. */
  private static void refuseUnplain(JWT token) throws ParseException {
    if (!(token instanceof SignedJWT signed)) return;
    try {
      PlainTokens.plainHeader(signed.getParsedString());
      PlainTokens.refuseNullAudience(signed);
    } catch (java.text.ParseException e) {
      throw new ParseException(e.getMessage(), e);
    }
  }

  /**
   * The answer of the token endpoint, read as strict JSON, as Nimbus reads a token: a member twice or a sign after
   * the object refuses it. Nimbus's own reading of an answer would take a number with a sign of control after it.
   */
  private static JSONObject strictlyRead(HTTPResponse response) throws ParseException {
    response.ensureStatusCode(HTTPResponse.SC_OK);
    response.ensureEntityContentType(ContentType.APPLICATION_JSON, "json");
    Map<String, Object> members;
    try {
      members = com.nimbusds.jose.util.JSONObjectUtils.parse(response.getBody());
    } catch (java.text.ParseException e) {
      throw new ParseException(e.getMessage(), e);
    }
    // Gson answers the text null with no object at all.
    if (members == null) throw new ParseException("Invalid JSON object");
    return new JSONObject(members);
  }

  private Known known(Map<String, Object> claims) {
    return new Known(String.valueOf(claims.get("sub")), name(claims), roles(claims));
  }

  /** Who brings the token that the provider has made for this address: a person, or an admitted program in its own name. */
  private Known bearer(Request request, String audience) {
    var bearer = tokens.bearer(request.headers().get("authorization"), audience);
    return bearer.program() == null ? known(bearer.claims()) : program(bearer.program());
  }

  /** A program has the roles that whoever runs the application gave it, whatever its token says. */
  private Known program(String name) {
    return new Known("program:" + name, name, provider.programs().get(name));
  }

  private static String name(Map<String, Object> claims) {
    for (String claim : List.of("name", "preferred_username")) {
      if (claims.get(claim) instanceof String name && !name.isBlank()) return name;
    }
    return String.valueOf(claims.get("sub"));
  }

  /** Goes down the path to the claim. Whoever has no roles there has none. */
  private Set<String> roles(Map<String, Object> claims) {
    Object found = claims.get(provider.roles());
    if (found == null) {
      found = claims;
      for (String step : provider.roles().split("\\.")) found = found instanceof Map<?, ?> inner ? inner.get(step) : null;
    }
    if (found instanceof String one) return Set.of(one);
    Set<String> roles = new HashSet<>();
    if (found instanceof List<?> many) many.forEach(role -> roles.add(String.valueOf(role)));
    return Set.copyOf(roles);
  }

  /** Ends the session here and at the provider. Otherwise the next one at this browser would be the same person again. */
  private Answer leave(Request request) {
    sessions.take(request.cookie(sessionCookie));
    URI end = metadata.endSession();
    String to = end == null ? "/ui/"
        : ProviderAddress.of(end, ProviderAddress.leave(provider.client(), provider.address().resolve("/ui/"))).toString();
    return new Answer(204, Map.of("Location", to, "Cache-Control", "no-store",
        "Set-Cookie", cookie(sessionCookie, "", "; Max-Age=0")), null);
  }

  /** Lax, because the way back from the provider is a link from another site. */
  private String cookie(String name, String value, String more) {
    return name + "=" + value + "; Path=/; HttpOnly; SameSite=Lax" + (provider.encrypted() ? "; Secure" : "") + more;
  }

  /** @param reason for the operator. It names no token, no code and no person */
  private static Answer failed(int status, String text, String reason) {
    Failures.report("A sign-in has failed: " + reason);
    return new Answer(status, Map.of("Cache-Control", "no-store",
        "Content-Security-Policy", "default-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"),
        """
        <!doctype html>
        <html lang="en">
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width">
        <title>Not signed in</title>
        <h1>You are not signed in</h1>
        <p>%s</p>
        <p><a href="%s">Try again</a></p>
        </html>
        """.formatted(text, IN));
  }
}
