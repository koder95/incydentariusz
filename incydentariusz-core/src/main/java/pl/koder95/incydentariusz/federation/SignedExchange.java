package pl.koder95.incydentariusz.federation;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Wspólne zasady podpisywania odpowiedzi centrali. Podpis obejmuje żądanie i jego losową wartość,
 * więc nie da się podsunąć odpowiedzi starej ani na inne pytanie.
 */
public final class SignedExchange {

  public static final String BASE_PATH = "/api/federation/v1";
  public static final String NONCE = "Incydentariusz-Nonce";
  public static final String AUTHORIZATION = "Incydentariusz-Authorization";
  public static final String SIGNATURE = "Incydentariusz-Signature";

  /** Największa treść żądania i odpowiedzi. */
  public static final int MAX_BODY = 10 * 1024 * 1024;

  private static final Pattern NONCE_FORMAT = Pattern.compile("[A-Za-z0-9_-]{22,64}");

  private SignedExchange() {}

  public static boolean isNonce(String value) {
    return value != null && NONCE_FORMAT.matcher(value).matches();
  }

  /**
   * Dane do podpisania; {@code path} obejmuje parametry zapytania, w postaci z żądania. Pola przed
   * treścią nie zawierają znaku nowego wiersza.
   */
  public static byte[] data(String method, String path, String nonce, int status, byte[] body) {
    byte[] head =
        (method + "\n" + path + "\n" + nonce + "\n" + status + "\n")
            .getBytes(StandardCharsets.UTF_8);
    ByteArrayOutputStream out = new ByteArrayOutputStream(head.length + body.length);
    out.writeBytes(head);
    out.writeBytes(body);
    return out.toByteArray();
  }
}
