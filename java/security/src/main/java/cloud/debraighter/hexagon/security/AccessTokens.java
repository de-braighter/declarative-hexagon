package cloud.debraighter.hexagon.security;

import cloud.debraighter.hexagon.Problem;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.RateLimitReachedException;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.text.ParseException;
import java.time.Clock;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Checks the access token that a program brings, so that it acts for a person or as itself. The provider has to have made
 * it for this address: a token for another application is worth nothing here, and one from here nothing there.
 */
final class AccessTokens {
  /** What a provider writes into an ID token only. That one says who has signed in, and lets nobody in. */
  private static final Set<String> OF_AN_ID_TOKEN = Set.of("nonce", "at_hash", "c_hash");
  private static final int MAX_LENGTH = 16_384;

  private final String issuer;
  private final Set<JWSAlgorithm> signatures;
  private final JWKSource<SecurityContext> keys;
  private final BooleanSupplier keysAreKnown;
  private final Clock clock;

  /** @param keysAreKnown whether the provider has answered when its keys were read the last time */
  AccessTokens(String issuer, Set<JWSAlgorithm> signatures, JWKSource<SecurityContext> keys, BooleanSupplier keysAreKnown, Clock clock) {
    this.issuer = issuer;
    this.signatures = signatures;
    this.keys = keys;
    this.keysAreKnown = keysAreKnown;
    this.clock = clock;
  }

  /**
   * What the token says about the person, or about the program that got it for itself. Whatever is wrong with it is a {@link Problem}, which does not say more
   * than the caller has to know.
   *
   * @param authorization the header, or null
   * @param audience the address that the token has to be made for
   * @param programs whether a token that a program got for itself counts too
   */
  Map<String, Object> claims(String authorization, String audience, boolean programs) {
    if (authorization == null) throw new Problem(401, "An access token of the provider is needed");
    if (authorization.length() > MAX_LENGTH || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) throw refused();
    try {
      SignedJWT token = SignedJWT.parse(PlainTokens.plainHeader(authorization.substring(7).strip()));
      PlainTokens.refuseNullAudience(token);
      JWTClaimsSet claims = checking(audience).process(token, null);
      // Nimbus takes an exp of null as there, and would then never let the token run out.
      if (claims.getExpirationTime() == null || isIdToken(claims) || isBlank(claims.getSubject()) || !programs && !isOfAPerson(claims)) throw refused();
      return claims.toJSONObject();
    } catch (RateLimitReachedException e) {
      // The token names a key that the provider did not have a moment ago.
      throw keysAreKnown.getAsBoolean() ? refused() : unavailable();
    } catch (KeySourceException e) {
      throw unavailable();
    } catch (ParseException | BadJOSEException | JOSEException e) {
      throw refused();
    }
  }

  private DefaultJWTProcessor<SecurityContext> checking(String audience) {
    var processor = new DefaultJWTProcessor<SecurityContext>();
    processor.setJWSTypeVerifier(new DefaultJOSEObjectTypeVerifier<>(new JOSEObjectType("at+jwt"), new JOSEObjectType("application/at+jwt"), JOSEObjectType.JWT, null));
    processor.setJWSKeySelector(new StrongKeys(signatures, keys));
    processor.setJWTClaimsSetVerifier(new DefaultJWTClaimsVerifier<>(audience, new JWTClaimsSet.Builder().issuer(issuer).build(), Set.of("exp", "sub")) {
      @Override
      protected Date currentTime() {
        return Date.from(clock.instant());
      }
    });
    return processor;
  }

  private static boolean isIdToken(JWTClaimsSet claims) {
    return "ID".equalsIgnoreCase(String.valueOf(claims.getClaim("typ"))) || OF_AN_ID_TOKEN.stream().anyMatch(name -> claims.getClaim(name) != null);
  }

  private static boolean isBlank(String subject) {
    return subject == null || subject.isBlank();
  }

  /** A program can get a token for itself. There is no standard sign of that, so these are the ones that providers use. */
  private static boolean isOfAPerson(JWTClaimsSet claims) {
    String subject = claims.getSubject();
    boolean itself = subject.endsWith("@clients")
        || Stream.of("client_id", "azp", "appid").anyMatch(name -> subject.equals(claims.getClaim(name)))
        // Some providers name a person this way too, but then the token says what the person has allowed.
        || subject.equals(claims.getClaim("oid")) && claims.getClaim("scp") == null;
    boolean said = "app".equals(claims.getClaim("idtyp")) || List.of("client-credentials", "client_credentials").contains(String.valueOf(claims.getClaim("gty")))
        || String.valueOf(claims.getClaim("preferred_username")).startsWith("service-account-");
    return !itself && !said;
  }

  private static Problem refused() {
    return new Problem(401, "This access token does not count here");
  }

  private static Problem unavailable() {
    return new Problem(503, "The provider cannot be reached to check the access token. Try again later");
  }
}
