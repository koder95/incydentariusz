package pl.koder95.incydentariusz.dependency;

import java.util.regex.Pattern;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Dane zależności z formularza, sprawdzone i bez zbędnych odstępów.
 *
 * @param ecosystem ekosystem
 * @param name nazwa, np. {@code org.apache.logging.log4j:log4j-core}
 * @param version wersja albo zakres wersji
 * @param purl identyfikator purl; {@code null}, gdy go nie podano
 */
public record DependencyDetails(
    DependencyEcosystem ecosystem, String name, String version, String purl) {

  private static final Pattern PURL = Pattern.compile("pkg:[A-Za-z][A-Za-z0-9.+-]*/\\S+");

  public DependencyDetails {
    if (ecosystem == null) {
      throw new RuleViolationException("Wybierz ekosystem zależności.");
    }
    name = required(name, 300, "Nazwa zależności");
    version = required(version, 100, "Wersja");
    purl = purl == null || purl.isBlank() ? null : required(purl, 500, "Identyfikator purl");
    if (purl != null && !PURL.matcher(purl).matches()) {
      throw new RuleViolationException(
          "Identyfikator purl ma postać pkg:rodzaj/nazwa@wersja, np. pkg:npm/lodash@4.17.21.");
    }
  }

  private static String required(String text, int max, String label) {
    if (text == null || text.isBlank()) {
      throw new RuleViolationException(label + ": uzupełnij to pole.");
    }
    String stripped = text.strip();
    if (stripped.length() > max) {
      throw new RuleViolationException(label + ": najwyżej " + max + " znaków.");
    }
    return stripped;
  }
}
