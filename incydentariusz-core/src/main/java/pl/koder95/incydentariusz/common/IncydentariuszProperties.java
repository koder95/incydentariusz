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
 * @param baseUrl publiczny adres instancji, z którego powstają linki w e-mailach
 * @param mailFrom nadawca e-maili wysyłanych przez serwis
 * @param mode tryb pracy: centrala albo informator
 */
@ConfigurationProperties("incydentariusz")
public record IncydentariuszProperties(
    String mainInformantEmail,
    String adminPassword,
    @DefaultValue({"acme", "kdr"}) List<String> reservedSlugs,
    @DefaultValue("Europe/Warsaw") ZoneId timeZone,
    boolean demoData,
    @DefaultValue("http://localhost:8080") String baseUrl,
    @DefaultValue("Incydentariusz <no-reply@incydentariusz.local>") String mailFrom,
    @DefaultValue("INFORMANT") InstanceMode mode) {

  /** Czy ta instancja jest centralą. */
  public boolean isCentral() {
    return mode == InstanceMode.CENTRAL;
  }

  public IncydentariuszProperties {
    reservedSlugs =
        reservedSlugs == null
            ? List.of()
            : reservedSlugs.stream().map(Slugs::normalize).filter(s -> s != null).toList();
    mode = mode == null ? InstanceMode.INFORMANT : mode;
    timeZone = timeZone == null ? ZoneId.of("Europe/Warsaw") : timeZone;
    baseUrl = baseUrl == null || baseUrl.isBlank() ? "http://localhost:8080" : baseUrl.strip();
    baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    mailFrom =
        mailFrom == null || mailFrom.isBlank()
            ? "Incydentariusz <no-reply@incydentariusz.local>"
            : mailFrom.strip();
  }
}
