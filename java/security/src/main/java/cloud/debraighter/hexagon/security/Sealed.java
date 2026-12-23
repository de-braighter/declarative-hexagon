package cloud.debraighter.hexagon.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Gives a text away so that it can be neither read nor changed, and comes back only for a while. So the
 * one who asks has to keep it, and many who ask cost no memory here. The key lives as long as this process.
 */
final class Sealed {
  private static final String CIPHER = "AES/GCM/NoPadding";
  private static final int KEY_BITS = 256;
  private static final int TAG_BITS = 128;
  private static final int VECTOR_BYTES = 12;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final SecretKey key;
  private final Clock clock;
  private final Duration life;

  Sealed(Clock clock, Duration life) {
    this.clock = clock;
    this.life = life;
    try {
      KeyGenerator keys = KeyGenerator.getInstance("AES");
      keys.init(KEY_BITS);
      key = keys.generateKey();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  String seal(String text) {
    byte[] vector = new byte[VECTOR_BYTES];
    RANDOM.nextBytes(vector);
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    ByteBuffer plain = ByteBuffer.allocate(Long.BYTES + bytes.length).putLong(clock.instant().plus(life).toEpochMilli()).put(bytes);
    try {
      byte[] closed = cipher(Cipher.ENCRYPT_MODE, vector).doFinal(plain.array());
      return Base64.getUrlEncoder().withoutPadding()
          .encodeToString(ByteBuffer.allocate(VECTOR_BYTES + closed.length).put(vector).put(closed).array());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Null if it is not from here, was changed or has taken too long. */
  String open(String sealed) {
    if (sealed == null) return null;
    try {
      byte[] all = Base64.getUrlDecoder().decode(sealed);
      if (all.length <= VECTOR_BYTES) return null;
      ByteBuffer plain = ByteBuffer.wrap(
          cipher(Cipher.DECRYPT_MODE, all).doFinal(all, VECTOR_BYTES, all.length - VECTOR_BYTES));
      if (plain.getLong() <= clock.millis()) return null;
      return StandardCharsets.UTF_8.decode(plain).toString();
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return null;
    }
  }

  private Cipher cipher(int mode, byte[] vector) throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance(CIPHER);
    cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, vector, 0, VECTOR_BYTES));
    return cipher;
  }
}
