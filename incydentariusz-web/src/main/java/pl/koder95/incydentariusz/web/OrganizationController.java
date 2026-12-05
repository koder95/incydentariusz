package pl.koder95.incydentariusz.web;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Group;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Project;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Organizacje (podmioty), ich grupy incydentów, projekty i rejestracja informatora. */
@Controller
class OrganizationController {

  private final MockData data;

  OrganizationController(MockData data) {
    this.data = data;
  }

  @GetMapping("/orgs")
  String list(Model model) {
    model.addAttribute("pageTitle", "Organizacje");
    model.addAttribute("orgs", data.orgs());
    return "orgs/list";
  }

  @GetMapping("/orgs/{slug}")
  String detail(@PathVariable String slug, Model model) {
    Org org = org(slug, model, "overview");
    model.addAttribute("pageTitle", org.name());
    model.addAttribute("incidents", data.incidentsOfOrg(org.slug()));
    model.addAttribute("projects", data.projectsOf(org.slug()));
    model.addAttribute("informants", data.informantsOf(org.slug()));
    model.addAttribute("hasInfGroup", data.group(org.slug(), "inf").isPresent());
    return "orgs/detail";
  }

  @GetMapping("/orgs/{slug}/groups")
  String groups(@PathVariable String slug, Model model) {
    Org org = org(slug, model, "groups");
    model.addAttribute("pageTitle", "Grupy incydentów · " + org.name());
    model.addAttribute("groups", data.groupsOf(org.slug()));
    return "orgs/groups";
  }

  @GetMapping("/orgs/{slug}/groups/{group}")
  String group(@PathVariable String slug, @PathVariable String group, Model model) {
    Org org = find(slug);
    Group g =
        data.group(org.slug(), group).orElseThrow(() -> new NotFoundException(slug + "/" + group));
    model.addAttribute("pageTitle", g.name() + " · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("group", g);
    model.addAttribute("incidents", data.incidentsOfGroup(org.slug(), g.slug()));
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

  @GetMapping("/projects/{org}/{slug}")
  String project(@PathVariable("org") String orgSlug, @PathVariable String slug, Model model) {
    Org org = find(orgSlug);
    Project project =
        data.project(org.slug(), slug)
            .orElseThrow(() -> new NotFoundException(orgSlug + "/" + slug));
    model.addAttribute("pageTitle", project.name() + " · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("project", project);
    model.addAttribute(
        "incidents",
        data.incidentsOfOrg(org.slug()).stream()
            .filter(i -> i.affected().stream().anyMatch(a -> a.endsWith(project.name())))
            .toList());
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Organizacje", "/orgs"),
            new Crumb(org.name(), "/orgs/" + org.slug()),
            new Crumb(project.name(), null)));
    return "orgs/project";
  }

  @GetMapping("/orgs/{slug}/informants/new")
  String newInformant(@PathVariable String slug, Model model) {
    Org org = find(slug);
    boolean hasInfGroup = data.group(org.slug(), "inf").isPresent();
    model.addAttribute("pageTitle", "Rejestracja informatora · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("hasInfGroup", hasInfGroup);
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

  private Org org(String slug, Model model, String activeTab) {
    Org org = find(slug);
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
                data.groupsOf(org.slug()).size())));
    model.addAttribute(
        "breadcrumbs", List.of(new Crumb("Organizacje", "/orgs"), new Crumb(org.name(), null)));
    return org;
  }

  private Org find(String slug) {
    return data.org(slug).orElseThrow(() -> new NotFoundException(slug));
  }
}
