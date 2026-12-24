package pl.koder95.incydentariusz.web.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.MarkdownRenderer;
import pl.koder95.incydentariusz.incident.DetailsScope;
import pl.koder95.incydentariusz.incident.Diagnosis;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentAffected;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.RelatedIncidents;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.vulnerability.RemediationReport;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityKind;

/**
 * Incydenty w postaci publicznej, czyli takiej, jaką widzi gość. Typy odpowiedzi są osobne, żeby
 * nowe pole encji albo widoku nie trafiło do API samo.
 *
 * <p>Ukryte szczegóły (R-INC-8) nie są odczytywane, a odpowiedź nie zdradza, że je ukryto: wygląda
 * jak incydent, który ma tylko podsumowanie.
 */
@Component
class PublicIncidents {

  private final IncidentService incidents;
  private final DiagnosisService diagnosis;
  private final RemediationService remediation;
  private final RelatedIncidents related;
  private final AccessPolicy access;
  private final MarkdownRenderer markdown;
  private final IncydentariuszProperties properties;

  PublicIncidents(
      IncidentService incidents,
      DiagnosisService diagnosis,
      RemediationService remediation,
      RelatedIncidents related,
      AccessPolicy access,
      MarkdownRenderer markdown,
      IncydentariuszProperties properties) {
    this.incidents = incidents;
    this.diagnosis = diagnosis;
    this.remediation = remediation;
    this.related = related;
    this.access = access;
    this.markdown = markdown;
    this.properties = properties;
  }

  /** Organizacja, grupa, projekt albo kategoria. */
  record Named(String slug, String name) {}

  /**
   * Incydent na liście.
   *
   * @param id identyfikator {@code INC-…}
   * @param url strona incydentu
   * @param summary podsumowanie jako zwykły tekst albo {@code null}
   * @param project projekt organizacji albo {@code null}
   * @param detectedDateOnly czy znany jest tylko dzień wykrycia; {@code detectedAt} wskazuje wtedy
   *     jego południe w strefie serwisu
   */
  record Summary(
      String id,
      String url,
      String title,
      String summary,
      Severity severity,
      IncidentStatus status,
      Named organization,
      Named group,
      Named project,
      Instant detectedAt,
      boolean detectedDateOnly,
      Instant publishedAt,
      Instant updatedAt) {}

  /**
   * Szczegóły incydentu. Pola {@code description}, {@code impact}, {@code rootCause} i {@code
   * recommendations} to bezpieczny HTML albo {@code null}.
   *
   * @param leakedData rodzaje danych, których dotyczy wyciek; {@code slug} to stała nazwa
   * @param affected dodatkowe organizacje i projekty, które potwierdziły powiązanie
   * @param remediationReport opublikowany raport naprawczy albo {@code null}
   */
  record Detail(
      Summary incident,
      List<Named> categories,
      List<Named> leakedData,
      String leakedDataNote,
      String description,
      String impact,
      String rootCause,
      String recommendations,
      List<Affected> affected,
      List<Event> timeline,
      List<Ioc> iocs,
      List<Reference> references,
      List<Related> related,
      Report remediationReport) {}

  /** Dodatkowy podmiot; {@code reference} to slug organizacji albo {@code organizacja/projekt}. */
  record Affected(String reference, String name) {}

  /**
   * Wpis osi czasu; {@code text} to bezpieczny HTML.
   *
   * @param dateOnly czy znany jest tylko dzień; {@code at} wskazuje wtedy jego południe
   */
  record Event(Instant at, boolean dateOnly, TimelineEntryType type, String text) {}

  record Ioc(IocType type, String value, String note) {}

  record Reference(String label, String url) {}

  record Related(String id, String url, String title) {}

  /** Raport naprawczy; {@code summary} to bezpieczny HTML. */
  record Report(Instant publishedAt, String summary, List<Vulnerability> vulnerabilities) {}

  record Vulnerability(
      VulnerabilityKind kind,
      String id,
      String title,
      BigDecimal cvss,
      RemediationStatus status,
      String fixedVersion,
      String note) {}

  Summary summary(Incident i) {
    return new Summary(
        i.getPublicId(),
        url(i.getPublicId()),
        i.getTitle(),
        i.getSummary(),
        i.getSeverity(),
        i.getStatus(),
        new Named(i.getOwnerOrganization().getSlug(), i.getOwnerOrganization().getName()),
        new Named(i.getGroup().getSlug(), i.getGroup().getName()),
        i.getProject() == null
            ? null
            : new Named(i.getProject().getSlug(), i.getProject().getName()),
        i.getDetectedAt(),
        i.isDetectedDateOnly(),
        i.getPublishedAt(),
        i.getUpdatedAt());
  }

  /** Szczegóły opublikowanego incydentu; pusty wynik dla szkicu i nieznanego identyfikatora. */
  Optional<Detail> find(String publicId) {
    return IncidentId.tryParse(publicId)
        .flatMap(incidents::find)
        .filter(i -> access.canView(null, i))
        .map(i -> access.canSeeDetails(null, i) ? detail(i) : withheld(i));
  }

  private Detail withheld(Incident i) {
    return new Detail(
        summary(i),
        categories(i),
        List.of(),
        null,
        null,
        null,
        null,
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null);
  }

  private Detail detail(Incident i) {
    Diagnosis d = diagnosis.of(i);
    return new Detail(
        summary(i),
        categories(i),
        i.getLeakedData().stream().sorted().map(k -> new Named(k.name(), k.label())).toList(),
        i.getLeakedDataNote(),
        html(i.getDescriptionMd()),
        html(i.getImpact()),
        html(i.getRootCause()),
        html(i.getRecommendations()),
        i.getAffected().stream()
            .filter(IncidentAffected::isPublic)
            .map(a -> new Affected(a.getReference(), a.getName()))
            .sorted(java.util.Comparator.comparing(Affected::reference))
            .toList(),
        d.timeline().stream()
            .map(
                e -> new Event(e.getOccurredAt(), e.isDateOnly(), e.getType(), html(e.getTextMd())))
            .toList(),
        d.iocs().stream().map(x -> new Ioc(x.getType(), x.getValue(), x.getNote())).toList(),
        d.references().stream().map(r -> new Reference(r.getLabel(), r.getUrl())).toList(),
        related.of(i, DetailsScope.PUBLIC).stream()
            .map(r -> new Related(r.publicId(), url(r.publicId()), r.title()))
            .toList(),
        remediation
            .report(i)
            .filter(RemediationReport::isPublished)
            .map(this::report)
            .orElse(null));
  }

  private Report report(RemediationReport r) {
    return new Report(
        r.getPublishedAt(),
        html(r.getSummaryMd()),
        r.getItems().stream()
            .map(v ->
                new Vulnerability(
                    v.getKind(),
                    v.getRefId(),
                    v.getTitle(),
                    v.getCvssScore(),
                    v.getStatus(),
                    v.getFixedVersion(),
                    v.getNote()))
            .toList());
  }

  private static List<Named> categories(Incident i) {
    return i.getCategories().stream()
        .map((Category c) -> new Named(c.getSlug(), c.getName()))
        .sorted(java.util.Comparator.comparing(Named::slug))
        .toList();
  }

  private String html(String md) {
    return md == null || md.isBlank() ? null : markdown.render(md);
  }

  private String url(String publicId) {
    return properties.baseUrl() + "/incidents/" + publicId;
  }
}
