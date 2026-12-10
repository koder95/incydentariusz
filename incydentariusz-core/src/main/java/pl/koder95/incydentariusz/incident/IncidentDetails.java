package pl.koder95.incydentariusz.incident;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

/**
 * Treść incydentu podawana przy tworzeniu i edycji.
 *
 * @param title tytuł, do 300 znaków
 * @param summary krótkie podsumowanie, do 1000 znaków
 * @param descriptionMd opis przebiegu w Markdownie
 * @param impact wpływ incydentu (Markdown)
 * @param rootCause przyczyna źródłowa (Markdown)
 * @param recommendations rekomendacje (Markdown)
 * @param severity ocena ważności
 * @param cvssScore opcjonalna ocena w skali CVSS, 0,0–10,0
 * @param projectSlug slug projektu organizacji, którego dotyczy incydent; opcjonalny
 * @param detectedAt chwila wykrycia
 * @param occurredAt chwila wystąpienia, jeśli znana; nie później niż wykrycie
 * @param categorySlugs slugi kategorii ze słownika
 */
public record IncidentDetails(
    @NotBlank @Size(max = 300) String title,
    @Size(max = 1000) String summary,
    @Size(max = 100_000) String descriptionMd,
    @Size(max = 10_000) String impact,
    @Size(max = 10_000) String rootCause,
    @Size(max = 10_000) String recommendations,
    @NotNull Severity severity,
    @DecimalMin("0.0") @DecimalMax("10.0") @Digits(integer = 2, fraction = 1) BigDecimal cvssScore,
    String projectSlug,
    @NotNull Instant detectedAt,
    Instant occurredAt,
    Set<String> categorySlugs) {

  public IncidentDetails {
    summary = blankToNull(summary);
    descriptionMd = blankToNull(descriptionMd);
    impact = blankToNull(impact);
    rootCause = blankToNull(rootCause);
    recommendations = blankToNull(recommendations);
    projectSlug = blankToNull(projectSlug);
    categorySlugs = categorySlugs == null ? Set.of() : Set.copyOf(categorySlugs);
  }

  /** Treść bez sekcji diagnozy (wpływ, przyczyna, rekomendacje). */
  public IncidentDetails(
      String title,
      String summary,
      String descriptionMd,
      Severity severity,
      BigDecimal cvssScore,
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
        cvssScore,
        projectSlug,
        detectedAt,
        occurredAt,
        categorySlugs);
  }

  private static String blankToNull(String text) {
    return text == null || text.isBlank() ? null : text.strip();
  }
}
