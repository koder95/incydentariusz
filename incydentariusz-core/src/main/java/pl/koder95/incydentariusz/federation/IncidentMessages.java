package pl.koder95.incydentariusz.federation;

import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.attachment.AttachmentService;
import pl.koder95.incydentariusz.incident.Diagnosis;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentAffected;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.vulnerability.RemediationReport;
import pl.koder95.incydentariusz.vulnerability.RemediationService;

/**
 * Buduje treść wysyłaną do centrali: tylko to, co widzi gość (R-FED-7). Ukryte szczegóły dochodzą
 * wyłącznie po włączeniu ich udostępniania.
 */
@Component
class IncidentMessages {

  private final DiagnosisService diagnosis;
  private final RemediationService remediation;
  private final AttachmentService attachments;
  private final AccessPolicy access;
  private final SyncProperties properties;

  IncidentMessages(
      DiagnosisService diagnosis,
      RemediationService remediation,
      AttachmentService attachments,
      AccessPolicy access,
      SyncProperties properties) {
    this.diagnosis = diagnosis;
    this.remediation = remediation;
    this.attachments = attachments;
    this.access = access;
    this.properties = properties;
  }

  /** Treść bez numeru rewizji. */
  @Transactional(propagation = Propagation.MANDATORY)
  IncidentMessage of(Incident i) {
    if (!access.canView(null, i)) {
      throw new IllegalStateException("Szkice nie opuszczają instancji.");
    }
    boolean open = access.canSeeDetails(null, i);
    return build(
        i,
        open || properties.shareHiddenDetails(),
        !open && properties.shareHiddenDetails(),
        // Niepotwierdzone wskazanie nie jest publiczne, więc nie opuszcza instancji.
        i.getAffected().stream()
            .filter(IncidentAffected::isConfirmed)
            .map(IncidentMessages::affected)
            .sorted(Comparator.comparing(IncidentMessage.Affected::reference))
            .toList(),
        properties.shareAttachments() ? attachments.hasAny(i) : null);
  }

  /**
   * Treść, którą centrala pokazuje innym informatorom: dokładnie to, co widzi gość. Szczegóły
   * udostępnione centrali jako ukryte nie wychodzą dalej niezależnie od ustawień (R-FED-7).
   */
  @Transactional(propagation = Propagation.MANDATORY)
  IncidentMessage forGuest(Incident i) {
    if (!access.canView(null, i)) {
      throw new IllegalStateException("Szkice nie opuszczają instancji.");
    }
    return build(i, access.canSeeDetails(null, i), false, List.of(), null);
  }

  private IncidentMessage build(
      Incident i,
      boolean details,
      boolean hidden,
      List<IncidentMessage.Affected> affected,
      Boolean hasAttachments) {
    Diagnosis d = details ? diagnosis.of(i) : new Diagnosis(List.of(), List.of(), List.of());
    return new IncidentMessage(
        0,
        i.getOwnerOrganization().getSlug(),
        new IncidentMessage.Named(i.getGroup().getSlug(), i.getGroup().getName()),
        i.getProject() == null
            ? null
            : new IncidentMessage.Named(i.getProject().getSlug(), i.getProject().getName()),
        i.getTitle(),
        i.getSummary(),
        i.getSeverity(),
        i.getStatus(),
        i.getDetectedAt(),
        i.getOccurredAt(),
        i.isDetectedDateOnly(),
        i.isOccurredDateOnly(),
        i.getPublishedAt(),
        i.getResolvedAt(),
        i.getUpdatedAt(),
        i.getCategories().stream().map(Category::getSlug).sorted().toList(),
        hidden,
        details ? i.getDescriptionMd() : null,
        details ? i.getImpact() : null,
        details ? i.getRootCause() : null,
        details ? i.getRecommendations() : null,
        details ? i.getLeakedData().stream().sorted().toList() : List.of(),
        details ? i.getLeakedDataNote() : null,
        d.timeline().stream()
            .map(e ->
                new IncidentMessage.Event(
                    e.getType(), e.getOccurredAt(), e.isDateOnly(), e.getTextMd()))
            .toList(),
        d.iocs().stream()
            .map(x -> new IncidentMessage.Ioc(x.getType(), x.getValue(), x.getNote()))
            .toList(),
        d.references().stream()
            .map(r -> new IncidentMessage.Reference(r.getLabel(), r.getUrl()))
            .toList(),
        details ? affected : List.of(),
        details
            ? remediation
                .report(i)
                .filter(RemediationReport::isPublished)
                .map(IncidentMessages::report)
                .orElse(null)
            : null,
        hasAttachments);
  }

  private static IncidentMessage.Affected affected(IncidentAffected a) {
    boolean requested = a.getHideRequest() == HideRequest.PENDING;
    return new IncidentMessage.Affected(
        a.getReference(),
        a.getProject() == null ? null : a.getProject().getName(),
        a.isHidden(),
        requested ? a.getHideRequestedAt() : null,
        requested ? a.getHideReason() : null);
  }

  private static IncidentMessage.Report report(RemediationReport r) {
    return new IncidentMessage.Report(
        r.getPublishedAt(),
        r.getSummaryMd(),
        r.getItems().stream()
            .map(v ->
                new IncidentMessage.Vulnerability(
                    v.getKind(),
                    v.getRefId(),
                    v.getTitle(),
                    v.getCvssScore(),
                    v.getStatus(),
                    v.getFixedVersion(),
                    v.getNote()))
            .toList());
  }
}
