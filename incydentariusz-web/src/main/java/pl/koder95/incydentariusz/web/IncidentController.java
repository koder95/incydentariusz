package pl.koder95.incydentariusz.web;

import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Incident;
import pl.koder95.incydentariusz.web.view.Views.IncidentDetail;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Lista, szczegóły (z zakładkami CVE/CWE i raportu naprawczego) oraz formularz incydentu. */
@Controller
@RequestMapping("/incidents")
class IncidentController {

  private final MockData data;

  IncidentController(MockData data) {
    this.data = data;
  }

  @GetMapping
  String list(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String severity,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String org,
      Model model) {
    // Wpisany pełny identyfikator prowadzi wprost do incydentu.
    if (q != null && data.incident(q.trim()).isPresent()) {
      return "redirect:/incidents/" + data.incident(q.trim()).get().publicId();
    }
    List<Incident> found = data.incidents(q, severity, status, org);
    model.addAttribute("pageTitle", "Incydenty");
    model.addAttribute("q", q == null ? "" : q);
    model.addAttribute("incidents", found);
    model.addAttribute("count", found.size());
    model.addAttribute(
        "severities",
        Arrays.stream(Severity.values())
            .map(s -> new Option(s.name(), Chip.of(s).label(), s.name().equals(severity)))
            .toList());
    model.addAttribute(
        "statuses",
        Arrays.stream(IncidentStatus.values())
            .filter(IncidentStatus::isPublic)
            .map(s -> new Option(s.name(), Chip.of(s).label(), s.name().equals(status)))
            .toList());
    model.addAttribute(
        "orgOptions",
        data.orgs().stream()
            .map(o -> new Option(o.slug(), o.name(), o.slug().equals(org)))
            .toList());
    model.addAttribute(
        "filtered", q != null && !q.isBlank() || severity != null || status != null || org != null);
    return "incidents/list";
  }

  @GetMapping("/{publicId}")
  String detail(@PathVariable String publicId, Model model) {
    IncidentDetail detail = prepare(publicId, "overview", model);
    model.addAttribute("pageTitle", detail.incident().publicId());
    return "incidents/detail";
  }

  @GetMapping("/{publicId}/vulnerabilities")
  String vulnerabilities(@PathVariable String publicId, Model model) {
    IncidentDetail detail = prepare(publicId, "vulnerabilities", model);
    model.addAttribute("pageTitle", "CVE / CWE · " + detail.incident().publicId());
    model.addAttribute(
        "remediationStatuses",
        Arrays.stream(RemediationStatus.values())
            .map(s -> new Option(s.name(), Chip.of(s).label(), false))
            .toList());
    return "incidents/vulnerabilities";
  }

  @GetMapping("/{publicId}/remediation")
  String remediation(@PathVariable String publicId, Model model) {
    IncidentDetail detail = prepare(publicId, "remediation", model);
    model.addAttribute("pageTitle", "Raport naprawczy · " + detail.incident().publicId());
    return "incidents/remediation";
  }

  @GetMapping("/new")
  String create(Model model) {
    model.addAttribute("pageTitle", "Zgłoś incydent");
    form(model, null);
    return "incidents/form";
  }

  @GetMapping("/{publicId}/edit")
  String edit(@PathVariable String publicId, Model model) {
    IncidentDetail detail = data.detail(find(publicId));
    model.addAttribute("pageTitle", "Edycja · " + detail.incident().publicId());
    form(model, detail);
    return "incidents/form";
  }

  private void form(Model model, IncidentDetail detail) {
    Incident incident = detail == null ? null : detail.incident();
    model.addAttribute("editing", detail != null);
    model.addAttribute("detail", detail);
    model.addAttribute(
        "orgOptions",
        data.orgs().stream()
            .map(o ->
                new Option(
                    o.slug(),
                    o.code() + " – " + o.name(),
                    incident != null
                        ? o.slug().equals(incident.orgSlug())
                        : "acme".equals(o.slug())))
            .toList());
    model.addAttribute(
        "groupOptions",
        data.groupsOf(incident != null ? incident.orgSlug() : "acme").stream()
            .filter(g -> !g.archived())
            .map(g ->
                new Option(
                    g.slug(),
                    g.code() + " – " + g.name(),
                    incident != null
                        ? g.slug().equals(incident.groupSlug())
                        : "web".equals(g.slug())))
            .toList());
    model.addAttribute(
        "severities",
        Arrays.stream(Severity.values())
            .map(s ->
                new Option(
                    s.name(),
                    Chip.of(s).label(),
                    incident != null && Chip.of(s).equals(incident.severity())))
            .toList());
    model.addAttribute(
        "timelineTypes",
        Arrays.stream(TimelineEntryType.values())
            .map(t -> new Option(t.name(), Chip.of(t).label(), false))
            .toList());
    model.addAttribute(
        "iocTypes",
        Arrays.stream(IocType.values()).map(t -> new Option(t.name(), t.name(), false)).toList());
    model.addAttribute("categories", data.categories());
    model.addAttribute(
        "idPreview", incident != null ? incident.publicId() : "INC-ACME-WEB-2026-____");
    model.addAttribute(
        "breadcrumbs",
        incident == null
            ? List.of(new Crumb("Incydenty", "/incidents"), new Crumb("Nowy", null))
            : List.of(
                new Crumb("Incydenty", "/incidents"),
                new Crumb(incident.publicId(), "/incidents/" + incident.publicId()),
                new Crumb("Edycja", null)));
  }

  private IncidentDetail prepare(String publicId, String activeTab, Model model) {
    Incident incident = find(publicId);
    IncidentDetail detail = data.detail(incident);
    String base = "/incidents/" + incident.publicId();
    model.addAttribute("detail", detail);
    model.addAttribute("i", incident);
    model.addAttribute(
        "tabs",
        List.of(
            new Tab("Przegląd", base, "overview".equals(activeTab), null),
            new Tab(
                "CVE / CWE",
                base + "/vulnerabilities",
                "vulnerabilities".equals(activeTab),
                detail.vulnerabilities().size()),
            new Tab(
                "Raport naprawczy", base + "/remediation", "remediation".equals(activeTab), null)));
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Incydenty", "/incidents"),
            new Crumb(incident.orgName(), "/orgs/" + incident.orgSlug()),
            new Crumb(incident.publicId(), null)));
    return detail;
  }

  private Incident find(String publicId) {
    return data.incident(publicId).orElseThrow(() -> new NotFoundException(publicId));
  }
}
