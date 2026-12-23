package pl.koder95.incydentariusz.common;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Adresy stron podawane przez użytkowników. Trafiają do atrybutu {@code href}, więc dozwolone są
 * tylko pełne adresy HTTP i HTTPS (nie np. {@code javascript:}).
 */
public final class WebAddresses {

  /** Największa długość adresu (kolumny {@code website} i {@code repo_url}). */
  public static final int MAX_LENGTH = 500;

  private WebAddresses() {}

  /**
   * Sprawdza adres instancji informatora. Składa się z niego dalsze adresy, więc nie może mieć
   * danych logowania, zapytania ani fragmentu.
   *
   * @return adres bez ukośnika na końcu
   * @throws RuleViolationException gdy to nie jest taki adres HTTPS
   */
  public static String instance(String raw) {
    String address = optional(raw);
    URI uri = address == null ? null : URI.create(address);
    if (uri == null
        || !"https".equalsIgnoreCase(uri.getScheme())
        || uri.getRawUserInfo() != null
        || uri.getRawQuery() != null
        || uri.getRawFragment() != null) {
      throw new RuleViolationException(
          "Podaj adres instancji zaczynający się od https://, bez parametrów i danych logowania.");
    }
    return address.replaceAll("/+$", "");
  }

  /**
   * Sprawdza opcjonalny adres.
   *
   * @param raw adres wpisany przez użytkownika
   * @return adres bez białych znaków na brzegach albo {@code null}, gdy wejście jest puste
   * @throws RuleViolationException gdy to nie jest pełny adres HTTP lub HTTPS albo jest za długi
   */
  public static String optional(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String address = raw.strip();
    if (address.length() > MAX_LENGTH) {
      throw new RuleViolationException("Adres może mieć najwyżej " + MAX_LENGTH + " znaków.");
    }
    try {
      URI uri = new URI(address);
      if (uri.getHost() != null
          && ("https".equalsIgnoreCase(uri.getScheme())
              || "http".equalsIgnoreCase(uri.getScheme()))) {
        return address;
      }
    } catch (URISyntaxException e) {
      // Ten sam komunikat co dla niedozwolonego schematu.
    }
    throw new RuleViolationException("Podaj pełny adres zaczynający się od https:// lub http://.");
  }
}
