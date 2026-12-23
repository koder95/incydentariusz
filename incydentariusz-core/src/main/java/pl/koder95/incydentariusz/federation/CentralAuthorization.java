package pl.koder95.incydentariusz.federation;

import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

/**
 * Upoważnienie centrali: klucz roboczy z terminem ważności, podpisany kluczem głównym właściciela.
 * Nie jest tajne.
 *
 * <p>Nowsze upoważnienie unieważnia wszystkie starsze. Osobna lista unieważnień nie jest potrzebna:
 * po przejęciu klucza roboczego właściciel wydaje nowe upoważnienie.
 *
 * @param issuedAt kiedy je wydano; rozstrzyga, które jest nowsze
 * @param validUntil od kiedy jest nieważne
 * @param key publiczny klucz roboczy
 * @param encoded postać do przesłania
 */
public record CentralAuthorization(
    Instant issuedAt, Instant validUntil, PublicKey key, String encoded) {

  private static final String PURPOSE = "incydentariusz-central-authorization-v1";

  /**
   * Wydaje upoważnienie.
   *
   * @param root prywatny klucz główny
   * @param working publiczny klucz roboczy
   * @return upoważnienie w postaci {@code dane.podpis}
   */
  public static String issue(
      PrivateKey root, PublicKey working, Instant issuedAt, Instant validUntil) {
    byte[] data =
        String.join(
                "\n",
                issuedAt.truncatedTo(ChronoUnit.SECONDS).toString(),
                validUntil.truncatedTo(ChronoUnit.SECONDS).toString(),
                CentralKeys.encode(working))
            .getBytes(StandardCharsets.UTF_8);
    return CentralKeys.encode(data)
        + "."
        + CentralKeys.encode(CentralKeys.sign(root, PURPOSE, data));
  }

  /**
   * Odczytuje upoważnienie po sprawdzeniu podpisu. Terminu ważności nie sprawdza; robi to {@link
   * CentralTrust}.
   *
   * @throws UntrustedCentralException gdy jest uszkodzone albo podpisał je kto inny
   */
  static CentralAuthorization read(String encoded, PublicKey root) {
    try {
      String[] parts = encoded.strip().split("\\.", -1);
      byte[] data = Base64.getUrlDecoder().decode(parts[0]);
      // Treść jest czytana dopiero po sprawdzeniu podpisu.
      if (parts.length != 2
          || !CentralKeys.verify(root, PURPOSE, data, Base64.getUrlDecoder().decode(parts[1]))) {
        throw new UntrustedCentralException(
            "Upoważnienia centrali nie podpisał klucz główny właściciela.");
      }
      String[] fields = new String(data, StandardCharsets.UTF_8).split("\n", -1);
      return new CentralAuthorization(
          Instant.parse(fields[0]),
          Instant.parse(fields[1]),
          CentralKeys.publicKey(fields[2]),
          encoded.strip());
    } catch (IllegalArgumentException
        | java.time.DateTimeException
        | ArrayIndexOutOfBoundsException e) {
      throw new UntrustedCentralException("Upoważnienie centrali jest uszkodzone.");
    }
  }
}
