package pl.koder95.incydentariusz.common;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reguły slugów.
 *
 * <p>Slugi organizacji i grup incydentów wchodzą do identyfikatora {@code INC-AAA-BBB-YYYY-NNNN},
 * więc składają się tylko z małych liter i cyfr (2–16 znaków), bez myślników. Slugi projektów i
 * kategorii nie trafiają do identyfikatora i mogą zawierać myślniki.
 */
public final class Slugs {

  /** Slug organizacji lub grupy incydentów. */
  public static final Pattern ID_PART = Pattern.compile("[a-z0-9]{2,16}");

  /** Slug projektu lub kategorii: małe litery, cyfry i myślniki wewnątrz, do 40 znaków. */
  public static final Pattern HYPHENATED = Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?");

  private Slugs() {}

  /**
   * Normalizuje slug: usuwa białe znaki z brzegów i zamienia litery na małe.
   *
   * @param raw slug wpisany przez użytkownika
   * @return slug znormalizowany albo {@code null}, gdy wejście jest puste
   */
  public static String normalize(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    return raw.strip().toLowerCase(Locale.ROOT);
  }

  /**
   * Normalizuje i sprawdza slug organizacji lub grupy.
   *
   * @param raw slug wpisany przez użytkownika
   * @return slug znormalizowany
   * @throws RuleViolationException gdy slug jest pusty lub ma niedozwolony format
   */
  public static String requireIdPart(String raw) {
    return require(raw, ID_PART, "2–16 małych liter lub cyfr, bez myślników");
  }

  /**
   * Normalizuje i sprawdza slug projektu lub kategorii.
   *
   * @param raw slug wpisany przez użytkownika
   * @return slug znormalizowany
   * @throws RuleViolationException gdy slug jest pusty lub ma niedozwolony format
   */
  public static String requireHyphenated(String raw) {
    return require(raw, HYPHENATED, "do 40 małych liter, cyfr i myślników");
  }

  private static String require(String raw, Pattern pattern, String rule) {
    String slug = normalize(raw);
    if (slug == null || !pattern.matcher(slug).matches()) {
      throw new RuleViolationException("Niepoprawny slug „%s”: dozwolone %s.".formatted(raw, rule));
    }
    return slug;
  }
}
