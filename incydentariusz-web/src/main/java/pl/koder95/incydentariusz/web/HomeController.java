package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.notification.NotificationService;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.CweEntry;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityCatalog;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Cwe;
import pl.koder95.incydentariusz.web.view.Views.SeverityStat;

/**
 * Dashboard: najnowsze incydenty i statystyki ważności z bazy. Informatorzy, CWE i obserwowane
 * pochodzą jeszcze z danych przykładowych (kamienie milowe 5, 6 i 8).
 */
@Controller
class HomeController {

  private final IncidentService incidents;
  private final IncidentStatistics statistics;
  private final OrganizationService organizations;
  private final ViewMapper views;
  private final InformantService informants;
  private final AccessPolicy access;
  private final NotificationService notifications;
  private final CurrentAccount account;
  private final RemediationService remediation;
  private final VulnerabilityCatalog catalog;

  HomeController(
      IncidentService incidents,
      IncidentStatistics statistics,
      OrganizationService organizations,
      ViewMapper views,
      InformantService informants,
      AccessPolicy access,
      NotificationService notifications,
      CurrentAccount account,
      RemediationService remediation,
      VulnerabilityCatalog catalog) {
    this.remediation = remediation;
    this.catalog = catalog;
    this.notifications = notifications;
    this.account = account;
    this.incidents = incidents;
    this.statistics = statistics;
    this.organizations = organizations;
    this.views = views;
    this.informants = informants;
    this.access = access;
  }

  @GetMapping("/")
  String home(Model model) {
    Map<Severity, Long> perSeverity = statistics.perSeverity();
    model.addAttribute("pageTitle", "Rejestr incydentów");
    model.addAttribute(
        "incidents",
        incidents
            .search(IncidentQuery.publicIncidents(), PageRequest.of(0, 5))
            .map(views::summary)
            .getContent());
    model.addAttribute(
        "stats",
        perSeverity.entrySet().stream()
            .map(e -> new SeverityStat(Chip.of(e.getKey()), e.getValue().intValue()))
            .toList());
    model.addAttribute(
        "totalIncidents", perSeverity.values().stream().mapToLong(Long::longValue).sum());
    model.addAttribute("totalOrgs", organizations.list().size());
    model.addAttribute(
        "totalInformants",
        access.canManageInformants(account.get()) ? informants.list().size() : null);
    model.addAttribute(
        "topCwes",
        remediation.topPublishedCwes(4).stream()
            .map(e ->
                new Cwe(
                    e.getKey(),
                    catalog.findCwe(e.getKey()).map(CweEntry::getName).orElse(""),
                    null,
                    null,
                    e.getValue()))
            .toList());
    AppUser user = account.get();
    model.addAttribute(
        "watched",
        user == null
            ? List.of()
            : notifications
                .inbox(user, PageRequest.of(0, 5))
                .map(n -> NotificationController.view(n, views))
                .getContent());
    return "index";
  }
}
