package pl.koder95.incydentariusz.web;

import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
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
  private final MockData data;

  HomeController(
      IncidentService incidents,
      IncidentStatistics statistics,
      OrganizationService organizations,
      ViewMapper views,
      MockData data) {
    this.incidents = incidents;
    this.statistics = statistics;
    this.organizations = organizations;
    this.views = views;
    this.data = data;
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
    model.addAttribute("totalInformants", data.informants().size());
    model.addAttribute("topCwes", data.cwes().stream().limit(4).toList());
    model.addAttribute("watched", data.notifications());
    return "index";
  }
}
