package pl.koder95.incydentariusz.common;

import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ustawienia serwisu z prefiksem {@code incydentariusz}.
 *
 * @param mainInformantEmail e-mail głównego informatora; przy starcie powstaje dla niego konto
 *     administratora tej instancji
 * @param adminPassword hasło administratora ustawiane przy każdym starcie: głównego informatora, a
 *     gdy go nie wskazano (centrala), właściciela serwisu; puste nie zmienia hasła
 * @param reservedSlugs slugi organizacji zastrzeżone dla właściciela serwisu niezależnie od
 *     zawartości bazy, domyślnie {@code acme} i {@code kdr}
 * @param timeZone strefa czasowa, w której wyświetlane i wprowadzane są daty
 * @param demoData czy przy pustej bazie założyć dane demonstracyjne (tylko do lokalnego rozwoju)
 */
@ConfigurationProperties("incydentariusz")
public record IncydentariuszProperties(
    String mainInformantEmail,
    String adminPassword,
    @DefaultValue({"acme", "kdr"}) List<String> reservedSlugs,
    @DefaultValue("Europe/Warsaw") ZoneId timeZone,
    boolean demoData) {

  public IncydentariuszProperties {
    reservedSlugs =
        reservedSlugs == null
            ? List.of()
            : reservedSlugs.stream().map(Slugs::normalize).filter(s -> s != null).toList();
    timeZone = timeZone == null ? ZoneId.of("Europe/Warsaw") : timeZone;
  }
}
