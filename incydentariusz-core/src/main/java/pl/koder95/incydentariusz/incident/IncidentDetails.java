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
 * @param descriptionMd opis w Markdownie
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
    @NotNull Severity severity,
    @DecimalMin("0.0") @DecimalMax("10.0") @Digits(integer = 2, fraction = 1) BigDecimal cvssScore,
    String projectSlug,
    @NotNull Instant detectedAt,
    Instant occurredAt,
    Set<String> categorySlugs) {

  public IncidentDetails {
    categorySlugs = categorySlugs == null ? Set.of() : Set.copyOf(categorySlugs);
  }
}
