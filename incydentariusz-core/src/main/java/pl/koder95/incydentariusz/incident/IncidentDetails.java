package pl.koder95.incydentariusz.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;

/**
 * Treść incydentu podawana przy tworzeniu i edycji. Żądania utworzenia incydentu (R-FED-8)
 * przesyłają ją jako JSON, więc nazw składowych nie wolno zmieniać.
 *
 * <p>Oceny CVSS się tu nie podaje: incydent pokazuje najwyższą ocenę spośród podpiętych CVE.
 *
 * @param title tytuł, do 300 znaków
 * @param summary krótkie podsumowanie, do 1000 znaków
 * @param descriptionMd opis przebiegu w Markdownie
 * @param impact wpływ incydentu (Markdown)
 * @param rootCause przyczyna źródłowa (Markdown)
 * @param recommendations rekomendacje (Markdown)
 * @param severity ocena ważności
 * @param projectSlug slug projektu organizacji, którego dotyczy incydent; opcjonalny
 * @param detectedAt chwila wykrycia
 * @param occurredAt chwila wystąpienia, jeśli znana; nie później niż wykrycie
 * @param categorySlugs slugi kategorii ze słownika
 * @param affected dodatkowe podmioty: {@code organizacja} albo {@code organizacja/projekt} (slugi)
 * @param leakedData rodzaje danych, których dotyczy wyciek
 * @param leakedDataNote uściślenie rodzaju danych, do 300 znaków; bez samych danych
 * @param detectedDateOnly czy znany jest tylko dzień wykrycia; chwila wskazuje wtedy jego południe,
 *     żeby inna strefa czasowa nie zmieniła daty
 * @param occurredDateOnly to samo dla wystąpienia
 */
public record IncidentDetails(
    @NotBlank @Size(max = 300) String title,
    @Size(max = 1000) String summary,
    @Size(max = 100_000) String descriptionMd,
    @Size(max = 10_000) String impact,
    @Size(max = 10_000) String rootCause,
    @Size(max = 10_000) String recommendations,
    @NotNull Severity severity,
    String projectSlug,
    @NotNull Instant detectedAt,
    Instant occurredAt,
    Set<String> categorySlugs,
    Set<String> affected,
    Set<LeakedData> leakedData,
    @Size(max = 300) String leakedDataNote,
    Boolean detectedDateOnly,
    Boolean occurredDateOnly) {

  public IncidentDetails {
    summary = blankToNull(summary);
    descriptionMd = blankToNull(descriptionMd);
    impact = blankToNull(impact);
    rootCause = blankToNull(rootCause);
    recommendations = blankToNull(recommendations);
    projectSlug = blankToNull(projectSlug);
    categorySlugs = categorySlugs == null ? Set.of() : Set.copyOf(categorySlugs);
    affected = affected == null ? Set.of() : Set.copyOf(affected);
    leakedData = leakedData == null ? Set.of() : Set.copyOf(leakedData);
    leakedDataNote = blankToNull(leakedDataNote);
    detectedDateOnly = Boolean.TRUE.equals(detectedDateOnly);
    occurredDateOnly = occurredAt != null && Boolean.TRUE.equals(occurredDateOnly);
  }

  /** Treść ze znanymi godzinami. */
  public IncidentDetails(
      String title,
      String summary,
      String descriptionMd,
      String impact,
      String rootCause,
      String recommendations,
      Severity severity,
      String projectSlug,
      Instant detectedAt,
      Instant occurredAt,
      Set<String> categorySlugs,
      Set<String> affected,
      Set<LeakedData> leakedData,
      String leakedDataNote) {
    this(
        title,
        summary,
        descriptionMd,
        impact,
        rootCause,
        recommendations,
        severity,
        projectSlug,
        detectedAt,
        occurredAt,
        categorySlugs,
        affected,
        leakedData,
        leakedDataNote,
        false,
        false);
  }

  /** Treść incydentu, który nie dotyczy wycieku danych. */
  public IncidentDetails(
      String title,
      String summary,
      String descriptionMd,
      String impact,
      String rootCause,
      String recommendations,
      Severity severity,
      String projectSlug,
      Instant detectedAt,
      Instant occurredAt,
      Set<String> categorySlugs,
      Set<String> affected) {
    this(
        title,
        summary,
        descriptionMd,
        impact,
        rootCause,
        recommendations,
        severity,
        projectSlug,
        detectedAt,
        occurredAt,
        categorySlugs,
        affected,
        Set.of(),
        null);
  }

  /** Treść bez dodatkowych podmiotów. */
  public IncidentDetails(
      String title,
      String summary,
      String descriptionMd,
      String impact,
      String rootCause,
      String recommendations,
      Severity severity,
      String projectSlug,
      Instant detectedAt,
      Instant occurredAt,
      Set<String> categorySlugs) {
    this(
        title,
        summary,
        descriptionMd,
        impact,
        rootCause,
        recommendations,
        severity,
        projectSlug,
        detectedAt,
        occurredAt,
        categorySlugs,
        Set.of());
  }

  /** Treść bez sekcji diagnozy (wpływ, przyczyna, rekomendacje). */
  public IncidentDetails(
      String title,
      String summary,
      String descriptionMd,
      Severity severity,
      String projectSlug,
      Instant detectedAt,
      Instant occurredAt,
      Set<String> categorySlugs) {
    this(
        title,
        summary,
        descriptionMd,
        null,
        null,
        null,
        severity,
        projectSlug,
        detectedAt,
        occurredAt,
        categorySlugs);
  }

  private static String blankToNull(String text) {
    // Przeglądarki wysyłają CRLF; jeden zapis wierszy nie udaje zmiany treści w historii.
    return text == null || text.isBlank() ? null : text.strip().replace("\r\n", "\n");
  }
}
