package pl.koder95.incydentariusz.user;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Szyfruje sekrety weryfikacji kodem (AES-256-GCM), więc sama kopia bazy nie wystarcza do liczenia
 * kodów. Klucz jest tylko w środowisku; bez niego nie da się włączyć weryfikacji.
 */
@Component
class TotpSecrets {

  private static final Logger log = LoggerFactory.getLogger(TotpSecrets.class);

  private static final int KEY_LENGTH = 32;
  private static final int IV_LENGTH = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;
  private final JdbcClient jdbc;

  /**
   * @throws IllegalArgumentException gdy klucz ma zły format; komunikat nie zawiera jego wartości
   */
  TotpSecrets(@Value("${incydentariusz.secrets-key:}") String key, JdbcClient jdbc) {
    this.key = key.isBlank() ? null : new SecretKeySpec(decode(key.strip()), "AES");
    this.jdbc = jdbc;
  }

  private static byte[] decode(String text) {
    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(text);
    } catch (IllegalArgumentException e) {
      bytes = new byte[0];
    }
    if (bytes.length != KEY_LENGTH) {
      throw new IllegalArgumentException(
          "INCYDENTARIUSZ_SECRETS_KEY musi mieć 32 bajty w Base64. Utwórz go poleceniem:"
              + " openssl rand -base64 32");
    }
    return bytes;
  }

  boolean isAvailable() {
    return key != null;
  }

  /** Szyfruje sekret; wynik da się odczytać tylko dla tego samego konta. */
  String encrypt(long userId, String secret) {
    byte[] iv = OneTimeTokens.randomBytes(IV_LENGTH);
    try {
      byte[] encrypted =
          cipher(Cipher.ENCRYPT_MODE, userId, iv).doFinal(secret.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder()
          .encodeToString(
              ByteBuffer.allocate(IV_LENGTH + encrypted.length).put(iv).put(encrypted).array());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Nie udało się zaszyfrować sekretu.", e);
    }
  }

  /** Odczytuje sekret; pusty wynik, gdy klucza brak albo jest inny niż przy szyfrowaniu. */
  Optional<String> decrypt(long userId, String stored) {
    if (key == null) {
      return Optional.empty();
    }
    try {
      byte[] bytes = Base64.getDecoder().decode(stored);
      byte[] iv = java.util.Arrays.copyOf(bytes, IV_LENGTH);
      return Optional.of(
          new String(
              cipher(Cipher.DECRYPT_MODE, userId, iv)
                  .doFinal(bytes, IV_LENGTH, bytes.length - IV_LENGTH),
              StandardCharsets.UTF_8));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private Cipher cipher(int mode, long userId, byte[] iv) throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
    cipher.updateAAD(("totp:" + userId).getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  /** Ile kont ma sekret, którego nie da się odczytać tym kluczem. */
  int unreadable() {
    record Row(long user, String secret) {}
    return (int)
        jdbc
            .sql("select user_id, encrypted_secret from user_totp")
            .query((rs, n) -> new Row(rs.getLong(1), rs.getString(2)))
            .list()
            .stream()
            .filter(r -> decrypt(r.user(), r.secret()).isEmpty())
            .count();
  }

  /**
   * Zły klucz nie zatrzymuje serwisu, bo kody zapasowe nadal działają, ale trzeba o nim wiedzieć.
   */
  @EventListener(ApplicationReadyEvent.class)
  void report() {
    int unreadable = unreadable();
    if (unreadable > 0) {
      log.error(
          "Klucz INCYDENTARIUSZ_SECRETS_KEY {}, a weryfikacji kodem używa kont: {}. Kody z"
              + " aplikacji tych kont nie działają; działają tylko kody zapasowe.",
          key == null ? "nie jest ustawiony" : "jest inny niż przy zapisie",
          unreadable);
    } else if (key == null) {
      log.info("Bez INCYDENTARIUSZ_SECRETS_KEY nie da się włączyć weryfikacji kodem.");
    }
  }
}
