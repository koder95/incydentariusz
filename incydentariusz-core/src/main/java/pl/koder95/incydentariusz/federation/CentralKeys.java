package pl.koder95.incydentariusz.federation;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Klucze i podpisy Ed25519 z JDK. Klucze są zapisywane w jednej linii (Base64 URL). */
public final class CentralKeys {

  private static final String ALGORITHM = "Ed25519";

  private CentralKeys() {}

  /** Nowa para kluczy z kryptograficznie bezpiecznego generatora. */
  public static KeyPair generate() {
    try {
      return KeyPairGenerator.getInstance(ALGORITHM).generateKeyPair();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Ta wersja Javy nie obsługuje Ed25519.", e);
    }
  }

  public static String encode(PublicKey key) {
    return encode(key.getEncoded());
  }

  public static String encode(PrivateKey key) {
    return encode(key.getEncoded());
  }

  static String encode(byte[] bytes) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /**
   * Odczytuje klucz publiczny.
   *
   * @throws IllegalArgumentException gdy tekst nie jest kluczem publicznym Ed25519
   */
  public static PublicKey publicKey(String text) {
    try {
      return KeyFactory.getInstance(ALGORITHM)
          .generatePublic(new X509EncodedKeySpec(Base64.getUrlDecoder().decode(text.strip())));
    } catch (GeneralSecurityException e) {
      throw new IllegalArgumentException("To nie jest klucz publiczny Ed25519.");
    }
  }

  /**
   * Odczytuje klucz prywatny. Komunikat błędu nie zawiera wartości ani przyczyny, bo mogłyby
   * zdradzić fragment sekretu w dzienniku.
   *
   * @throws IllegalArgumentException gdy tekst nie jest kluczem prywatnym Ed25519
   */
  public static PrivateKey privateKey(String text) {
    try {
      return privateKey(Base64.getUrlDecoder().decode(text.strip()));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalArgumentException("To nie jest klucz prywatny Ed25519.");
    }
  }

  static PrivateKey privateKey(byte[] pkcs8) throws GeneralSecurityException {
    return KeyFactory.getInstance(ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
  }

  /**
   * Podpisuje dane.
   *
   * @param purpose przeznaczenie podpisu; wchodzi do podpisywanych danych, więc podpisu złożonego w
   *     jednym celu nie da się użyć w innym
   */
  static byte[] sign(PrivateKey key, String purpose, byte[] data) {
    try {
      Signature signature = Signature.getInstance(ALGORITHM);
      signature.initSign(key);
      update(signature, purpose, data);
      return signature.sign();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Nie udało się złożyć podpisu.", e);
    }
  }

  /** Sprawdza podpis z {@link #sign}. Uszkodzony podpis jest po prostu niepoprawny. */
  static boolean verify(PublicKey key, String purpose, byte[] data, byte[] signed) {
    try {
      Signature signature = Signature.getInstance(ALGORITHM);
      signature.initVerify(key);
      update(signature, purpose, data);
      return signature.verify(signed);
    } catch (GeneralSecurityException e) {
      return false;
    }
  }

  private static void update(Signature signature, String purpose, byte[] data)
      throws GeneralSecurityException {
    signature.update(purpose.getBytes(StandardCharsets.UTF_8));
    signature.update((byte) 0);
    signature.update(data);
  }
}
