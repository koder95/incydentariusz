package pl.koder95.incydentariusz.web;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.dependency.DependencyDetails;
import pl.koder95.incydentariusz.dependency.DependencyEcosystem;
import pl.koder95.incydentariusz.dependency.DependencyService;
import pl.koder95.incydentariusz.dependency.DependencyVulnerability;
import pl.koder95.incydentariusz.dependency.ProjectDependency;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.vulnerability.CveEntry;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityCatalog;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.DependencyViews;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Option;

/**
 * Zastrzeżone zależności projektu (R-DEP-1–3). Każda metoda, także {@code GET}, zaczyna od
 * sprawdzenia uprawnień.
 */
@Controller
@RequestMapping("/projects/{org}/{slug}/dependencies")
class DependencyController {

  static final int PAGE_SIZE = 50;

  private final DependencyService dependencies;
  private final OrganizationService organizations;
  private final VulnerabilityCatalog catalog;
  private final AccessPolicy access;
  private final CurrentAccount account;

  DependencyController(
      DependencyService dependencies,
      OrganizationService organizations,
      VulnerabilityCatalog catalog,
      AccessPolicy access,
      CurrentAccount account) {
    this.dependencies = dependencies;
    this.organizations = organizations;
    this.catalog = catalog;
    this.access = access;
    this.account = account;
  }

  @GetMapping
  String list(
      @PathVariable String org,
      @PathVariable String slug,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    Project project = project(org, slug);
    String url = url(project);
    Page<ProjectDependency> found =
        dependencies.list(project, q, PageRequest.of(Pagers.number(page), PAGE_SIZE));
    Map<Long, List<DependencyVulnerability>> entries = dependencies.entries(found.getContent());
    Set<String> visible = visibleCves();
    model.addAttribute("pageTitle", "Zależności · " + project.getName());
    model.addAttribute("projectName", project.getName());
    model.addAttribute("url", url);
    model.addAttribute("q", q.strip());
    model.addAttribute("total", found.getTotalElements());
    model.addAttribute(
        "dependencies",
        found.getContent().stream()
            .map(d ->
                DependencyViews.row(d, url, entries.getOrDefault(d.getId(), List.of()), visible))
            .toList());
    model.addAttribute("pager", Pagers.of(found, url, Map.of("q", q.strip())));
    model.addAttribute("ecosystems", ecosystems(null));
    model.addAttribute("breadcrumbs", breadcrumbs(project, null));
    return "projects/dependencies";
  }

  @PostMapping
  String add(
      @PathVariable String org,
      @PathVariable String slug,
      @RequestParam String ecosystem,
      @RequestParam String name,
      @RequestParam String version,
      @RequestParam(required = false) String purl,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    try {
      ProjectDependency added = dependencies.add(project, details(ecosystem, name, version, purl));
      redirect.addFlashAttribute("flash", "Dodano zależność " + added.getName() + ".");
      return "redirect:" + url(project) + "/" + added.getId();
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:" + url(project);
    }
  }

  @GetMapping("/{id}")
  String detail(
      @PathVariable String org, @PathVariable String slug, @PathVariable long id, Model model) {
    Project project = project(org, slug);
    ProjectDependency dependency = dependencies.get(project, id);
    model.addAttribute("pageTitle", dependency.getName() + " · " + project.getName());
    model.addAttribute("projectName", project.getName());
    model.addAttribute("listUrl", url(project));
    model.addAttribute(
        "dependency",
        DependencyViews.row(
            dependency, url(project), dependencies.entries(dependency), visibleCves()));
    model.addAttribute("ecosystems", ecosystems(dependency.getEcosystem()));
    model.addAttribute("cweSuggestions", dependencies.suggestedCwes(dependency));
    model.addAttribute(
        "initialStatuses",
        List.of(
            new Option(
                RemediationStatus.SUSPECTED.name(), RemediationStatus.SUSPECTED.label(), true),
            new Option(
                RemediationStatus.CONFIRMED.name(), RemediationStatus.CONFIRMED.label(), false)));
    model.addAttribute("breadcrumbs", breadcrumbs(project, dependency.getName()));
    return "projects/dependency";
  }

  @PostMapping("/{id}")
  String update(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam String ecosystem,
      @RequestParam String name,
      @RequestParam String version,
      @RequestParam(required = false) String purl,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    return run(
        project,
        id,
        redirect,
        () -> {
          dependencies.update(project, id, details(ecosystem, name, version, purl));
          return "Zapisano dane zależności.";
        });
  }

  @PostMapping("/{id}/delete")
  String delete(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable long id,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    dependencies.delete(project, id);
    redirect.addFlashAttribute("flash", "Usunięto zależność.");
    return "redirect:" + url(project);
  }

  @PostMapping("/{id}/vulnerabilities")
  String link(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam String reference,
      @RequestParam(defaultValue = "SUSPECTED") String status,
      @RequestParam(required = false) String manualTitle,
      @RequestParam(required = false) String manualCvss,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    return run(
        project,
        id,
        redirect,
        () -> {
          BigDecimal cvss = IncidentController.decimal(manualCvss);
          return "Podpięto "
              + dependencies
                  .link(project, id, reference, status(status), manualTitle, cvss)
                  .getRefId()
              + ".";
        });
  }

  @PostMapping("/{id}/vulnerabilities/{linkId}")
  String change(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable long id,
      @PathVariable long linkId,
      @RequestParam String status,
      @RequestParam(required = false) String fixedVersion,
      @RequestParam(required = false) String note,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    return run(
        project,
        id,
        redirect,
        () -> {
          DependencyVulnerability link =
              dependencies.change(
                  project, id, linkId, status(status), fixedVersion, note, account.get());
          return link.getRefId() + ": " + link.getStatus().label() + ".";
        });
  }

  @PostMapping("/{id}/vulnerabilities/{linkId}/delete")
  String unlink(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable long id,
      @PathVariable long linkId,
      RedirectAttributes redirect) {
    Project project = project(org, slug);
    return run(
        project,
        id,
        redirect,
        () -> {
          dependencies.unlink(project, id, linkId);
          return "Odpięto wpis.";
        });
  }

  private interface Operation {
    String run();
  }

  /** Wykonuje zmianę i wraca na stronę zależności z komunikatem albo błędem. */
  private static String run(
      Project project, long id, RedirectAttributes redirect, Operation operation) {
    try {
      redirect.addFlashAttribute("flash", operation.run());
    } catch (ResourceNotFoundException e) {
      throw e;
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:" + url(project) + "/" + id;
  }

  /** Projekt, którego zależnościami oglądający może zarządzać (inaczej 403). */
  private Project project(String org, String slug) {
    Project project = organizations.getProject(org, slug);
    AccessPolicy.require(access.canManageDependencies(account.get(), project.getOrganization()));
    return project;
  }

  static String url(Project project) {
    return "/projects/"
        + project.getOrganization().getSlug()
        + "/"
        + project.getSlug()
        + "/dependencies";
  }

  /**
   * CVE, których strona w katalogu istnieje dla oglądającego. CVE znane tylko z zależności nie ma
   * go w katalogu (R-DEP-3), więc jest pokazywane bez odnośnika.
   */
  private Set<String> visibleCves() {
    return catalog.visibleCves(account.get()).stream()
        .map(CveEntry::getId)
        .collect(Collectors.toSet());
  }

  private static DependencyDetails details(
      String ecosystem, String name, String version, String purl) {
    DependencyEcosystem parsed =
        Arrays.stream(DependencyEcosystem.values())
            .filter(e -> e.name().equals(ecosystem))
            .findFirst()
            .orElse(null);
    return new DependencyDetails(parsed, name, version, purl);
  }

  private static RemediationStatus status(String text) {
    return Arrays.stream(RemediationStatus.values())
        .filter(s -> s.name().equals(text))
        .findFirst()
        .orElseThrow(() -> new DomainException("Nieznany stan naprawy: " + text));
  }

  private static List<Option> ecosystems(DependencyEcosystem selected) {
    return Arrays.stream(DependencyEcosystem.values())
        .map(e -> new Option(e.name(), e.label(), e == selected))
        .toList();
  }

  private static List<Crumb> breadcrumbs(Project project, String dependency) {
    String org = "/orgs/" + project.getOrganization().getSlug();
    Crumb organization = new Crumb(project.getOrganization().getName(), org);
    Crumb parent = new Crumb(project.getName(), url(project).replaceFirst("/dependencies$", ""));
    return dependency == null
        ? List.of(organization, parent, new Crumb("Zależności", null))
        : List.of(
            organization,
            parent,
            new Crumb("Zależności", url(project)),
            new Crumb(dependency, null));
  }
}
