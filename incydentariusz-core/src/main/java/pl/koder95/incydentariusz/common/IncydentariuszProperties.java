package pl.koder95.incydentariusz.common;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ustawienia serwisu z prefiksem {@code incydentariusz}.
 *
 * @param ownerEmail e-mail właściciela serwisu; przy pierwszym uruchomieniu powstaje dla niego
 *     konto administratora, do którego należą zastrzeżone slugi bez wskazanego właściciela
 * @param reservedSlugs slugi organizacji zastrzeżone dla właściciela serwisu niezależnie od
 *     zawartości bazy, domyślnie {@code acme} i {@code kdr}
 */
@ConfigurationProperties("incydentariusz")
public record IncydentariuszProperties(
    String ownerEmail, @DefaultValue({"acme", "kdr"}) List<String> reservedSlugs) {

  public IncydentariuszProperties {
    reservedSlugs =
        reservedSlugs == null
            ? List.of()
            : reservedSlugs.stream().map(Slugs::normalize).filter(s -> s != null).toList();
  }
}
