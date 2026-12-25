package cloud.debraighter.hexagon.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.Key;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.Set;

/**
 * The keys of the provider that may verify a token, as Nimbus selects them, without an RSA key of fewer than 2048
 * bits: such a key can be broken, and the Node.js build's jose takes none either. A token whose keys are all too
 * short finds no key, as one whose key is unknown.
 */
final class StrongKeys extends JWSVerificationKeySelector<SecurityContext> {
  static final int LEAST_RSA_BITS = 2048;

  StrongKeys(Set<JWSAlgorithm> signatures, JWKSource<SecurityContext> keys) {
    super(signatures, keys);
  }

  @Override
  public List<Key> selectJWSKeys(JWSHeader header, SecurityContext context) throws KeySourceException {
    return super.selectJWSKeys(header, context).stream().filter(StrongKeys::isStrong).toList();
  }

  private static boolean isStrong(Key key) {
    return !(key instanceof RSAPublicKey rsa) || rsa.getModulus().bitLength() >= LEAST_RSA_BITS;
  }
}
