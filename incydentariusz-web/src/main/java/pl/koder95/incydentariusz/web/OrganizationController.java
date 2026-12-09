package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.organization.SlugPolicy;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/**
 * Organizacje (podmioty), ich grupy incydentów i projekty. Informatorzy i kreator ich rejestracji
 * korzystają jeszcze z danych przykładowych (kamień milowy 8).
 */
@Controller
class OrganizationController {

  private final OrganizationService organizations;
  private final IncidentService incidents;
  private final IncidentStatistics statistics;
  private final SlugPolicy slugPolicy;
  private final ViewMapper views;
  private final MockData data;

  OrganizationController(
      OrganizationService organizations,
      IncidentService incidents,
      IncidentStatistics statistics,
      SlugPolicy slugPolicy,
      ViewMapper views,
      MockData data) {
    this.organizations = organizations;
    this.incidents = incidents;
    this.statistics = statistics;
    this.slugPolicy = slugPolicy;
    this.views = views;
    this.data = data;
  }

  @GetMapping("/orgs")
  String list(Model model) {
    Map<Long, Long> counts = statistics.perOrganization();
    model.addAttribute("pageTitle", "Organizacje");
    model.addAttribute("orgs", organizations.list().stream().map(o -> org(o, counts)).toList());
    return "orgs/list";
  }

  @GetMapping("/orgs/{slug}")
  String detail(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    Org org = header(organization, model, "overview");
    Map<Long, Long> perProject = statistics.perProject(organization);
    model.addAttribute("pageTitle", org.name());
    model.addAttribute("incidents", search(IncidentQuery.builder().organization(org.slug())));
    model.addAttribute(
        "projects",
        organizations.projects(org.slug()).stream()
            .map(p -> views.project(p, perProject))
            .toList());
    model.addAttribute("informants", data.informantsOf(org.slug()));
    model.addAttribute("hasInfGroup", hasInformantGroup(org.slug()));
    return "orgs/detail";
  }

  @GetMapping("/orgs/{slug}/groups")
  String groups(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    Org org = header(organization, model, "groups");
    Map<Long, Long> perGroup = statistics.perGroup(organization);
    model.addAttribute("pageTitle", "Grupy incydentów · " + org.name());
    model.addAttribute(
        "groups",
        organizations.groups(org.slug()).stream().map(g -> views.group(g, perGroup)).toList());
    return "orgs/groups";
  }

  @PostMapping("/orgs/{slug}/groups")
  String createGroup(
      @PathVariable String slug,
      @RequestParam("slug") String groupSlug,
      @RequestParam String name,
      @RequestParam(required = false) String description,
      RedirectAttributes redirect) {
    Organization organization = organizations.get(slug);
    try {
      IncidentGroup group =
          organizations.createGroup(organization.getSlug(), groupSlug, name, description);
      redirect.addFlashAttribute("flash", "Utworzono grupę " + group.getCode() + ".");
      return "redirect:/orgs/" + organization.getSlug() + "/groups/" + group.getSlug();
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/orgs/" + organization.getSlug() + "/groups";
    }
  }

  @GetMapping("/orgs/{slug}/groups/{group}")
  String group(@PathVariable String slug, @PathVariable String group, Model model) {
    IncidentGroup incidentGroup = organizations.getGroup(slug, group);
    Organization organization = incidentGroup.getOrganization();
    Org org = org(organization, statistics.perOrganization());
    Views.Group g = views.group(incidentGroup, statistics.perGroup(organization));
    model.addAttribute("pageTitle", g.name() + " · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("group", g);
    model.addAttribute(
        "incidents", search(IncidentQuery.builder().organization(org.slug()).group(g.slug())));
    model.addAttribute("idPattern", "INC-" + org.code() + "-" + g.code() + "-YYYY-NNNN");
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Organizacje", "/orgs"),
            new Crumb(org.name(), "/orgs/" + org.slug()),
            new Crumb("Grupy", "/orgs/" + org.slug() + "/groups"),
            new Crumb(g.code(), null)));
    return "orgs/group";
  }

  @PostMapping("/orgs/{slug}/groups/{group}/archive")
  String archiveGroup(
      @PathVariable String slug, @PathVariable String group, RedirectAttributes redirect) {
    IncidentGroup archived = organizations.archiveGroup(slug, group);
    redirect.addFlashAttribute(
        "flash",
        "Zarchiwizowano grupę " + archived.getCode() + ". Nie przyjmie nowych incydentów.");
    return "redirect:/orgs/"
        + archived.getOrganization().getSlug()
        + "/groups/"
        + archived.getSlug();
  }

  @GetMapping("/projects/{org}/{slug}")
  String project(@PathVariable("org") String orgSlug, @PathVariable String slug, Model model) {
    Project project = organizations.getProject(orgSlug, slug);
    Organization organization = project.getOrganization();
    Org org = org(organization, statistics.perOrganization());
    Views.Project view = views.project(project, statistics.perProject(organization));
    model.addAttribute("pageTitle", view.name() + " · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("project", view);
    model.addAttribute(
        "incidents", search(IncidentQuery.builder().organization(org.slug()).project(view.slug())));
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Organizacje", "/orgs"),
            new Crumb(org.name(), "/orgs/" + org.slug()),
            new Crumb(view.name(), null)));
    return "orgs/project";
  }

  @GetMapping("/orgs/{slug}/informants/new")
  String newInformant(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    Org org = org(organization, statistics.perOrganization());
    model.addAttribute("pageTitle", "Rejestracja informatora · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("hasInfGroup", hasInformantGroup(org.slug()));
    model.addAttribute("isKdr", "kdr".equals(org.slug()));
    model.addAttribute("nextNumber", "INF-0194");
    model.addAttribute("tokenPreview", "inf_7Hq2…(pokazywany raz po rejestracji)");
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Organizacje", "/orgs"),
            new Crumb(org.name(), "/orgs/" + org.slug()),
            new Crumb("Nowy informator", null)));
    return "orgs/informant-new";
  }

  private Org header(Organization organization, Model model, String activeTab) {
    Org org = org(organization, statistics.perOrganization());
    String base = "/orgs/" + org.slug();
    model.addAttribute("org", org);
    model.addAttribute(
        "tabs",
        List.of(
            new Tab("Przegląd", base, "overview".equals(activeTab), null),
            new Tab(
                "Grupy incydentów",
                base + "/groups",
                "groups".equals(activeTab),
                organizations.groups(org.slug()).size())));
    model.addAttribute(
        "breadcrumbs", List.of(new Crumb("Organizacje", "/orgs"), new Crumb(org.name(), null)));
    return org;
  }

  private Org org(Organization organization, Map<Long, Long> counts) {
    return views.org(
        organization,
        counts,
        organizations.projects(organization.getSlug()).size(),
        slugPolicy.isReserved(organization.getSlug()));
  }

  private boolean hasInformantGroup(String orgSlug) {
    return organizations.groups(orgSlug).stream()
        .anyMatch(g -> IncidentGroup.INFORMANT_GROUP_SLUG.equals(g.getSlug()));
  }

  private List<Views.Incident> search(IncidentQuery.Builder query) {
    return incidents
        .search(query.build(), PageRequest.of(0, IncidentController.PAGE_SIZE))
        .map(views::summary)
        .getContent();
  }
}
