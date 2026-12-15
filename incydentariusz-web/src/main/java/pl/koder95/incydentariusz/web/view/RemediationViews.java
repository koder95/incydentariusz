package pl.koder95.incydentariusz.web.view;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.MarkdownRenderer;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.IncidentVulnerability;
import pl.koder95.incydentariusz.vulnerability.RemediationReportItem;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.RemediationReport;
import pl.koder95.incydentariusz.web.view.Views.VulnerabilityLink;

/**
 * CVE/CWE incydentu i raport naprawczy z punktu widzenia oglądającego (R-VULN-4): zespół prowadzący
 * naprawę widzi bieżący stan, pozostali tylko migawkę z opublikowanego raportu.
 */
@Component
public class RemediationViews {

  private final RemediationService remediation;
  private final AccessPolicy access;
  private final MarkdownRenderer markdown;
  private final ViewMapper views;
  private final OrganizationService organizations;

  RemediationViews(
      RemediationService remediation,
      AccessPolicy access,
      MarkdownRenderer markdown,
      ViewMapper views,
      OrganizationService organizations) {
    this.organizations = organizations;
    this.remediation = remediation;
    this.access = access;
    this.markdown = markdown;
    this.views = views;
  }

  /**
   * Widok CVE/CWE i raportu.
   *
   * @param vulnerabilities wpisy widoczne dla oglądającego
   * @param report raport naprawczy
   */
  public record Remediation(List<VulnerabilityLink> vulnerabilities, RemediationReport report) {}

  /**
   * Buduje widok dla oglądającego, który widzi szczegóły incydentu.
   *
   * @param incident incydent
   * @param viewer oglądający; {@code null} dla gościa
   * @return wpisy i raport
   */
  public Remediation of(Incident incident, AppUser viewer) {
    boolean manage = access.canManageVulnerabilities(viewer, incident);
    Optional<pl.koder95.incydentariusz.vulnerability.RemediationReport> stored =
        remediation.report(incident);
    boolean published = stored.map(r -> r.isPublished()).orElse(false);
    List<Entry> entries;
    if (manage) {
      List<Project> projects = organizations.projects(incident.getOwnerOrganization().getSlug());
      entries =
          remediation.entries(incident).stream()
              .map(v -> new Entry(v.getStatus(), current(v, projects)))
              .toList();
    } else if (published) {
      entries =
          stored.get().getItems().stream().map(i -> new Entry(i.getStatus(), snapshot(i))).toList();
    } else {
      entries = List.of();
    }
    List<VulnerabilityLink> links = entries.stream().map(Entry::link).toList();
    String summaryMd = stored.map(r -> r.getSummaryMd()).orElse(null);
    String blocker = manage ? remediation.publicationBlocker(incident) : null;
    RemediationReport report =
        new RemediationReport(
            published,
            published ? views.display(stored.get().getPublishedAt()) : null,
            manage || published ? markdown.render(summaryMd) : null,
            manage ? summaryMd : null,
            filter(entries, Set.of(RemediationStatus.REMEDIATED)),
            filter(
                entries, Set.of(RemediationStatus.RISK_ACCEPTED, RemediationStatus.NOT_AFFECTED)),
            filter(entries, Set.of(RemediationStatus.SUSPECTED, RemediationStatus.CONFIRMED)),
            manage,
            manage && blocker == null,
            blocker);
    return new Remediation(links, report);
  }

  private record Entry(RemediationStatus status, VulnerabilityLink link) {}

  private static List<VulnerabilityLink> filter(
      List<Entry> entries, Set<RemediationStatus> statuses) {
    return entries.stream().filter(e -> statuses.contains(e.status())).map(Entry::link).toList();
  }

  private static VulnerabilityLink current(IncidentVulnerability v, List<Project> projects) {
    List<Option> options = new ArrayList<>();
    options.add(new Option(v.getStatus().name(), v.getStatus().label(), true));
    v.getStatus().allowedTransitions().stream()
        .sorted()
        .forEach(s -> options.add(new Option(s.name(), s.label(), false)));
    return new VulnerabilityLink(
        v.getRefId(),
        v.getKind().name(),
        v.getTitle(),
        score(v.getCvssScore()),
        Chip.of(v.getStatus()),
        v.getFixedVersion(),
        v.getNote(),
        v.getProject() == null ? null : v.getProject().getName(),
        v.getId(),
        projects.stream()
            .map(p ->
                new Option(
                    p.getSlug(),
                    p.getName(),
                    v.getProject() != null && v.getProject().getId().equals(p.getId())))
            .toList(),
        options);
  }

  private static VulnerabilityLink snapshot(RemediationReportItem item) {
    return new VulnerabilityLink(
        item.getRefId(),
        item.getKind().name(),
        item.getTitle(),
        score(item.getCvssScore()),
        Chip.of(item.getStatus()),
        item.getFixedVersion(),
        item.getNote(),
        item.getProjectName());
  }

  static String score(BigDecimal score) {
    return score == null ? null : score.setScale(1, java.math.RoundingMode.HALF_UP).toPlainString();
  }
}
