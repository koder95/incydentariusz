package pl.koder95.incydentariusz.incident;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import pl.koder95.incydentariusz.common.Slugs;

/**
 * Publiczny identyfikator incydentu w formacie {@code INC-AAA-BBB-YYYY-NNNN}, np. {@code
 * INC-ACME-WEB-2026-0042}.
 *
 * <p>{@code AAA} to slug organizacji, {@code BBB} slug jej grupy incydentów, {@code YYYY} rok
 * utworzenia, a {@code NNNN} numer kolejny w obrębie organizacji, grupy i roku. Numer ma co
 * najmniej cztery cyfry, a od 10000 rośnie bez obcinania. Slugi nie mają myślników, więc
 * identyfikator rozkłada się jednoznacznie. Wielkość liter przy parsowaniu nie ma znaczenia.
 *
 * @param organizationSlug slug organizacji, małymi literami
 * @param groupSlug slug grupy incydentów, małymi literami
 * @param year rok utworzenia
 * @param number numer kolejny, od 1
 */
public record IncidentId(String organizationSlug, String groupSlug, int year, int number) {

  private static final Pattern FORMAT =
      Pattern.compile(
          "INC-([A-Z0-9]{2,16})-([A-Z0-9]{2,16})-(\\d{4})-(\\d{4,9})", Pattern.CASE_INSENSITIVE);

  public IncidentId {
    organizationSlug = Slugs.requireIdPart(organizationSlug);
    groupSlug = Slugs.requireIdPart(groupSlug);
    if (year < 1000 || year > 9999) {
      throw new IllegalArgumentException("Rok poza zakresem: " + year);
    }
    if (number < 1) {
      throw new IllegalArgumentException("Numer incydentu musi być dodatni: " + number);
    }
  }

  /**
   * Odczytuje identyfikator z tekstu.
   *
   * @param text identyfikator, np. {@code inc-acme-web-2026-0042}
   * @return identyfikator
   * @throws IllegalArgumentException gdy tekst nie ma formatu {@code INC-AAA-BBB-YYYY-NNNN}
   */
  public static IncidentId parse(String text) {
    return tryParse(text)
        .orElseThrow(
            () -> new IllegalArgumentException("Niepoprawny identyfikator incydentu: " + text));
  }

  /**
   * Odczytuje identyfikator z tekstu, jeśli ma on właściwy format.
   *
   * @param text dowolny tekst, np. zapytanie z wyszukiwarki
   * @return identyfikator albo pusty wynik
   */
  public static Optional<IncidentId> tryParse(String text) {
    if (text == null) {
      return Optional.empty();
    }
    Matcher m = FORMAT.matcher(text.strip());
    if (!m.matches()) {
      return Optional.empty();
    }
    int number = Integer.parseInt(m.group(4));
    if (number < 1) {
      return Optional.empty();
    }
    return Optional.of(
        new IncidentId(m.group(1), m.group(2), Integer.parseInt(m.group(3)), number));
  }

  /**
   * Postać kanoniczna: wielkie litery, numer dopełniony zerami do czterech cyfr.
   *
   * @return np. {@code INC-ACME-WEB-2026-0042}
   */
  public String format() {
    return "INC-%s-%s-%04d-%04d"
        .formatted(
            organizationSlug.toUpperCase(Locale.ROOT),
            groupSlug.toUpperCase(Locale.ROOT),
            year,
            number);
  }

  /** Jak {@link #format()}. */
  @Override
  public String toString() {
    return format();
  }

  /**
   * Czy identyfikator należy do wskazanej organizacji i grupy.
   *
   * @param organizationSlug slug organizacji
   * @param groupSlug slug grupy
   * @return {@code true}, gdy oba slugi się zgadzają
   */
  public boolean belongsTo(String organizationSlug, String groupSlug) {
    return Objects.equals(this.organizationSlug, Slugs.normalize(organizationSlug))
        && Objects.equals(this.groupSlug, Slugs.normalize(groupSlug));
  }
}
