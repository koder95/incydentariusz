package pl.koder95.incydentariusz.federation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * Rozpoznaje oficjalną centralę właściciela (R-FED-5). Używa tego informator przy każdej odpowiedzi
 * centrali, a centrala przy starcie, żeby sprawdzić własny klucz.
 */
@Component
public class CentralTrust {

  static final String MESSAGE = "incydentariusz-central-message-v1";

  /** Dopuszczalna różnica zegarów między komputerem właściciela, centralą i informatorem. */
  static final Duration CLOCK_SKEW = Duration.ofHours(1);

  private final CentralRootKey root;
  private final Clock clock;

  CentralTrust(CentralRootKey root, Clock clock) {
    this.root = root;
    this.clock = clock;
  }

  /**
   * Sprawdza upoważnienie centrali.
   *
   * @param encoded upoważnienie przysłane przez centralę
   * @param known najnowsze upoważnienie widziane dotąd; {@code null} przy pierwszym połączeniu.
   *     Starsze od niego są unieważnione
   * @return sprawdzone upoważnienie; zapamiętane posłuży następnym razem jako {@code known}
   * @throws UntrustedCentralException gdy jest obce, uszkodzone, unieważnione albo przeterminowane
   */
  public CentralAuthorization check(String encoded, CentralAuthorization known) {
    if (root.key() == null) {
      throw new UntrustedCentralException(
          "Ta wersja aplikacji nie ma jeszcze wbudowanego klucza głównego centrali.");
    }
    if (encoded == null || encoded.isBlank()) {
      throw new UntrustedCentralException("Brak upoważnienia centrali.");
    }
    CentralAuthorization authorization = CentralAuthorization.read(encoded, root.key());
    Instant now = clock.instant();
    if (!now.isBefore(authorization.validUntil())) {
      throw new UntrustedCentralException(
          "Upoważnienie centrali wygasło " + authorization.validUntil() + ".");
    }
    if (authorization.issuedAt().isAfter(now.plus(CLOCK_SKEW))) {
      throw new UntrustedCentralException(
          "Upoważnienie centrali ma datę z przyszłości: " + authorization.issuedAt() + ".");
    }
    if (known != null
        && !known.encoded().equals(authorization.encoded())
        && !authorization.issuedAt().isAfter(known.issuedAt())) {
      throw new UntrustedCentralException(
          "Upoważnienie centrali jest unieważnione: wydano już nowsze.");
    }
    return authorization;
  }

  /**
   * Sprawdza podpis danych z centrali.
   *
   * @param authorization upoważnienie sprawdzone przez {@link #check}
   * @param data podpisane dane, dokładnie w odebranej postaci
   * @param signature podpis z {@link CentralSigner#sign}
   * @throws UntrustedCentralException gdy danych nie podpisał klucz z upoważnienia
   */
  public void verify(CentralAuthorization authorization, byte[] data, String signature) {
    byte[] signed;
    try {
      signed = Base64.getUrlDecoder().decode(signature == null ? "" : signature);
    } catch (IllegalArgumentException e) {
      signed = new byte[0];
    }
    if (!CentralKeys.verify(authorization.key(), MESSAGE, data, signed)) {
      throw new UntrustedCentralException("Danych nie podpisała oficjalna centrala.");
    }
  }
}
