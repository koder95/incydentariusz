package pl.koder95.incydentariusz.federation;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityKind;

/**
 * Incydent wysyłany przez informatora do centrali (R-FED-4). Typ jest osobny od encji, żeby nowe
 * pole nie wyszło z instancji samo. Bez autorów, bieżącego stanu luk, zadań i plików.
 *
 * <p>Incydent o ukrytych szczegółach wygląda tak samo jak incydent, który ma tylko podsumowanie
 * (R-FED-7).
 *
 * @param revision numer rewizji nadany przez informatora; rośnie z każdą zmianą treści
 * @param organization slug organizacji-właściciela
 * @param project główny projekt albo {@code null}
 * @param detectedDateOnly {@code true}, gdy znany jest tylko dzień wykrycia; inaczej pomijane
 * @param occurredDateOnly {@code true}, gdy znany jest tylko dzień wystąpienia; inaczej pomijane
 * @param leakedData rodzaje danych, których dotyczy wyciek; pomijane, gdy puste
 * @param detailsHidden {@code true} tylko wtedy, gdy informator udostępnia ukryte szczegóły
 * @param report opublikowany raport naprawczy albo {@code null}
 * @param attachments czy jest co najmniej jeden załącznik; {@code null}, gdy informator tego nie
 *     udostępnia (R-FED-9)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IncidentMessage(
    int revision,
    String organization,
    Named group,
    Named project,
    String title,
    String summary,
    Severity severity,
    IncidentStatus status,
    Instant detectedAt,
    Instant occurredAt,
    Boolean detectedDateOnly,
    Boolean occurredDateOnly,
    Instant publishedAt,
    Instant resolvedAt,
    Instant updatedAt,
    List<String> categories,
    boolean detailsHidden,
    String description,
    String impact,
    String rootCause,
    String recommendations,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) List<LeakedData> leakedData,
    String leakedDataNote,
    List<Event> timeline,
    List<Ioc> iocs,
    List<Reference> references,
    List<Affected> affected,
    Report report,
    Boolean attachments) {

  public IncidentMessage {
    detectedDateOnly = Boolean.TRUE.equals(detectedDateOnly) ? true : null;
    occurredDateOnly = Boolean.TRUE.equals(occurredDateOnly) ? true : null;
    categories = copy(categories);
    leakedData = copy(leakedData);
    timeline = copy(timeline);
    iocs = copy(iocs);
    references = copy(references);
    affected = copy(affected);
  }

  /** Grupa albo projekt. */
  public record Named(String slug, String name) {}

  /**
   * Wpis osi czasu; treść w Markdownie.
   *
   * @param dateOnly {@code true}, gdy znany jest tylko dzień; inaczej pomijane
   */
  public record Event(
      TimelineEntryType type,
      Instant occurredAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) Boolean dateOnly,
      String text) {
    public Event {
      dateOnly = Boolean.TRUE.equals(dateOnly) ? true : null;
    }
  }

  public record Ioc(IocType type, String value, String note) {}

  public record Reference(String label, String url) {}

  /**
   * Powiązanie potwierdzone u informatora.
   *
   * @param reference slug organizacji albo {@code organizacja/projekt}
   * @param projectName nazwa projektu albo {@code null}
   * @param hidden czy informator zna już decyzję centrali o ukryciu
   * @param hideRequestedAt chwila złożenia wniosku o ukrycie albo {@code null}
   */
  public record Affected(
      String reference,
      String projectName,
      boolean hidden,
      Instant hideRequestedAt,
      String hideReason) {}

  /** Raport naprawczy; podsumowanie w Markdownie. */
  public record Report(Instant publishedAt, String summary, List<Vulnerability> vulnerabilities) {
    public Report {
      vulnerabilities = copy(vulnerabilities);
    }
  }

  public record Vulnerability(
      VulnerabilityKind kind,
      String id,
      String title,
      BigDecimal cvss,
      RemediationStatus status,
      String fixedVersion,
      String note) {}

  IncidentMessage withRevision(int number) {
    return new IncidentMessage(
        number,
        organization,
        group,
        project,
        title,
        summary,
        severity,
        status,
        detectedAt,
        occurredAt,
        detectedDateOnly,
        occurredDateOnly,
        publishedAt,
        resolvedAt,
        updatedAt,
        categories,
        detailsHidden,
        description,
        impact,
        rootCause,
        recommendations,
        leakedData,
        leakedDataNote,
        timeline,
        iocs,
        references,
        affected,
        report,
        attachments);
  }

  private static <T> List<T> copy(List<T> items) {
    return items == null ? List.of() : List.copyOf(items);
  }
}
