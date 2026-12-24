package pl.koder95.incydentariusz.common;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Dane operatora instancji do stron prawnych i regulaminu (R-LAW-1).
 *
 * @param operator kto prowadzi serwis: imię i nazwisko albo nazwa; jest też administratorem danych
 * @param email adres do kontaktu, także w sprawie danych osobowych
 * @param address adres korespondencyjny; u osoby prywatnej może pozostać pusty
 * @param nip numer NIP
 * @param registry numer w rejestrze, np. „KRS 0000000000”
 * @param dataProtectionOfficer kontakt do inspektora ochrony danych, jeśli go wyznaczono
 * @param hosting dostawca serwera
 * @param mailProvider dostawca poczty
 * @param transfers opis przekazywania danych poza EOG; puste oznacza, że do niego nie dochodzi
 * @param backupDays po ilu dniach najpóźniej wygasa kopia zapasowa
 * @param dir katalog z własnymi tekstami ({@code privacy.md}, {@code terms.md}, {@code contact.md},
 *     {@code accessibility.md})
 * @param termsVersion wersja regulaminu; jej zmiana prosi zalogowane osoby o ponowną akceptację
 * @param required czy bez danych operatora wstrzymać rejestrację (w produkcji tak)
 */
@ConfigurationProperties("incydentariusz.legal")
public record LegalProperties(
    String operator,
    String email,
    String address,
    String nip,
    String registry,
    String dataProtectionOfficer,
    String hosting,
    String mailProvider,
    String transfers,
    @DefaultValue("30") int backupDays,
    Path dir,
    String termsVersion,
    boolean required) {

  /** Wersja wbudowanego regulaminu. Zmień ją przy każdej istotnej zmianie {@code terms.md}. */
  public static final String BUILT_IN_TERMS = "2026-12-24";

  /** Najmniejszy wiek osoby zakładającej konto. */
  public static final int MINIMUM_AGE = 16;

  public LegalProperties {
    operator = strip(operator);
    email = strip(email);
    address = strip(address);
    nip = strip(nip);
    registry = strip(registry);
    dataProtectionOfficer = strip(dataProtectionOfficer);
    hosting = strip(hosting);
    mailProvider = strip(mailProvider);
    transfers = strip(transfers);
    dir = dir == null || dir.toString().isBlank() ? null : dir;
    termsVersion = strip(termsVersion).isEmpty() ? BUILT_IN_TERMS : strip(termsVersion);
    if (termsVersion.length() > 40) {
      throw new IllegalArgumentException("Wersja regulaminu może mieć najwyżej 40 znaków.");
    }
  }

  /** Czy podano to, co najmniej potrzebne: kto prowadzi serwis i jak się z nim skontaktować. */
  public boolean isComplete() {
    return !operator.isEmpty() && !email.isEmpty();
  }

  /** Czy można zakładać konta: bez danych operatora nie da się spełnić obowiązku informacyjnego. */
  public boolean allowsRegistration() {
    return isComplete() || !required;
  }

  private static String strip(String value) {
    return value == null ? "" : value.strip();
  }
}
