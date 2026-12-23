package pl.koder95.incydentariusz.federation;

import java.security.PrivateKey;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

/**
 * Podpisuje dane w imieniu centrali. W trybie {@code CENTRAL} brak ważnego klucza roboczego
 * zatrzymuje start (R-FED-5); u informatora podpisywanie jest niedostępne.
 */
@Component
public class CentralSigner {

  /** Na ile przed końcem ważności zaczynają się ostrzeżenia w dzienniku. */
  static final Duration EXPIRY_WARNING = Duration.ofDays(14);

  private static final Logger log = LoggerFactory.getLogger(CentralSigner.class);

  private final PrivateKey key;
  private final CentralAuthorization authorization;
  private final Clock clock;

  CentralSigner(
      IncydentariuszProperties properties,
      CentralKeyProperties keys,
      CentralTrust trust,
      Clock clock) {
    this.clock = clock;
    if (!properties.isCentral()) {
      this.key = null;
      this.authorization = null;
      return;
    }
    try {
      this.authorization = trust.check(keys.authorization(), null);
      if (keys.key() == null || keys.key().isBlank()) {
        throw new IllegalArgumentException("Brak klucza roboczego (INCYDENTARIUSZ_CENTRAL_KEY).");
      }
      this.key = CentralKeys.privateKey(keys.key());
      // Klucz i upoważnienie mogą pochodzić z różnych plików; próbny podpis to wykrywa.
      byte[] probe = {1};
      trust.verify(
          authorization,
          probe,
          CentralKeys.encode(CentralKeys.sign(key, CentralTrust.MESSAGE, probe)));
    } catch (UntrustedCentralException | IllegalArgumentException e) {
      throw new IllegalStateException(
          "Tryb CENTRAL wymaga ważnego klucza roboczego i upoważnienia. "
              + e.getMessage()
              + " Zobacz „Klucze centrali” w README.");
    }
    log.info("Klucz roboczy centrali jest ważny do {}.", authorization.validUntil());
  }

  /** Upoważnienie, które centrala dołącza do podpisanych danych. */
  public String authorization() {
    requireValid();
    return authorization.encoded();
  }

  /**
   * Podpisuje dane kluczem roboczym.
   *
   * @return podpis do sprawdzenia przez {@link CentralTrust#verify}
   * @throws IllegalStateException gdy to nie centrala albo klucz wygasł w trakcie pracy
   */
  public String sign(byte[] data) {
    requireValid();
    return CentralKeys.encode(CentralKeys.sign(key, CentralTrust.MESSAGE, data));
  }

  /** Codziennie przypomina w dzienniku o kończącym się kluczu. */
  @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT24H")
  void warnBeforeExpiry() {
    if (authorization != null
        && clock.instant().plus(EXPIRY_WARNING).isAfter(authorization.validUntil())) {
      log.warn(
          "Klucz roboczy centrali jest ważny tylko do {}. Wydaj nowe upoważnienie.",
          authorization.validUntil());
    }
  }

  private void requireValid() {
    if (authorization == null) {
      throw new IllegalStateException("Dane podpisuje tylko centrala.");
    }
    if (!clock.instant().isBefore(authorization.validUntil())) {
      throw new IllegalStateException("Klucz roboczy centrali wygasł.");
    }
  }
}
