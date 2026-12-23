package pl.koder95.incydentariusz.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.attachment.Attachment;
import pl.koder95.incydentariusz.attachment.AttachmentFormat;
import pl.koder95.incydentariusz.attachment.AttachmentService;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.AffectedStatus;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.Membership;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.organization.SlugPolicy;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/**
 * Organizacje (podmioty), ich grupy incydentów, projekty i zespoły. Informatorzy i kreator ich
 * rejestracji korzystają jeszcze z danych przykładowych (kamień milowy 8).
 */
@Controller
class OrganizationController {

  private final OrganizationService organizations;
  private final MembershipService memberships;
  private final IncidentService incidents;
  private final IncidentStatistics statistics;
  private final SlugPolicy slugPolicy;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;
  private final MockData data;
  private final SubscriptionService subscriptions;

  private final AffectedService affected;
  private final AttachmentService attachments;

  OrganizationController(
      OrganizationService organizations,
      MembershipService memberships,
      IncidentService incidents,
      IncidentStatistics statistics,
      SlugPolicy slugPolicy,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views,
      MockData data,
      SubscriptionService subscriptions,
      AffectedService affected,
      AttachmentService attachments) {
    this.attachments = attachments;
    this.affected = affected;
    this.organizations = organizations;
    this.memberships = memberships;
    this.incidents = incidents;
    this.statistics = statistics;
    this.slugPolicy = slugPolicy;
    this.access = access;
    this.account = account;
    this.views = views;
    this.data = data;
    this.subscriptions = subscriptions;
  }

  @GetMapping("/orgs")
  String list(Model model) {
    Map<Long, Long> counts = statistics.perOrganization();
    model.addAttribute("pageTitle", "Organizacje");
    model.addAttribute("orgs", organizations.list().stream().map(o -> org(o, counts)).toList());
    model.addAttribute("canCreate", access.canCreateOrganization(account.get()));
    return "orgs/list";
  }

  @PostMapping("/orgs")
  String create(
      @RequestParam String slug,
      @RequestParam String name,
      @RequestParam(required = false) String website,
      @RequestParam(required = false) String description,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    AccessPolicy.require(access.canCreateOrganization(user));
    try {
      Organization created = organizations.create(slug, name, website, description, user);
      redirect.addFlashAttribute(
          "flash",
          "Założono organizację " + created.getCode() + ". Dodaj grupę, żeby zgłaszać incydenty.");
      return "redirect:/orgs/" + created.getSlug() + "/groups";
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/orgs";
    }
  }

  @PostMapping("/orgs/{slug}")
  String describe(
      @PathVariable String slug,
      @RequestParam String name,
      @RequestParam(required = false) String website,
      @RequestParam(required = false) String description,
      RedirectAttributes redirect) {
    Organization organization = manageable(slug);
    try {
      organizations.describe(organization.getSlug(), name, website, description);
      redirect.addFlashAttribute("flash", "Zapisano dane organizacji.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug();
  }

  @PostMapping("/orgs/{slug}/verified")
  String verify(
      @PathVariable String slug, @RequestParam boolean verified, RedirectAttributes redirect) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canVerifyOrganization(account.get()));
    organizations.markVerified(organization.getSlug(), verified);
    redirect.addFlashAttribute(
        "flash", verified ? "Oznaczono jako zweryfikowaną." : "Zdjęto znacznik weryfikacji.");
    return "redirect:/orgs/" + organization.getSlug();
  }

  @PostMapping("/orgs/{slug}/projects")
  String createProject(
      @PathVariable String slug,
      @RequestParam("slug") String projectSlug,
      @RequestParam String name,
      @RequestParam(required = false) String repoUrl,
      RedirectAttributes redirect) {
    Organization organization = manageable(slug);
    try {
      Project project =
          organizations.createProject(organization.getSlug(), projectSlug, name, repoUrl);
      redirect.addFlashAttribute("flash", "Dodano projekt " + project.getName() + ".");
      return "redirect:/projects/" + organization.getSlug() + "/" + project.getSlug();
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/orgs/" + organization.getSlug();
    }
  }

  @GetMapping("/orgs/{slug}")
  String detail(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    Org org = header(organization, model, "overview");
    Map<Long, Long> perProject = statistics.perProject(organization);
    model.addAttribute("pageTitle", org.name());
    model.addAttribute("incidents", search(IncidentQuery.builder().organization(org.slug())));
    model.addAttribute(
        "drafts",
        access.isMember(account.get(), organization)
            ? search(
                IncidentQuery.builder()
                    .organization(org.slug())
                    .includeDrafts(true)
                    .status(IncidentStatus.DRAFT))
            : List.of());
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
    Organization organization = manageable(slug);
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
        "follow", SubscriptionController.group(subscriptions, account.get(), incidentGroup));
    model.addAttribute("canManage", access.canManage(account.get(), organization));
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
    AccessPolicy.require(access.canManage(account.get(), organizations.get(slug)));
    IncidentGroup archived = organizations.archiveGroup(slug, group);
    redirect.addFlashAttribute(
        "flash",
        "Zarchiwizowano grupę " + archived.getCode() + ". Nie przyjmie nowych incydentów.");
    return "redirect:/orgs/"
        + archived.getOrganization().getSlug()
        + "/groups/"
        + archived.getSlug();
  }

  /** Cudze incydenty, które wskazują tę organizację albo jej projekty; tylko dla zarządcy. */
  @GetMapping("/orgs/{slug}/affected")
  String affected(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canDecideAffected(account.get(), organization));
    Org org = header(organization, model, "affected");
    model.addAttribute("pageTitle", "Wskazania · " + org.name());
    model.addAttribute(
        "mentions",
        affected.of(organization).stream()
            .sorted(Comparator.comparing(a -> a.getStatus() != AffectedStatus.PENDING))
            .map(a ->
                new Mention(
                    a.getId(),
                    a.getIncident().getPublicId(),
                    a.getIncident().getTitle(),
                    a.getIncident().getOwnerOrganization().getName(),
                    a.getName(),
                    a.getStatus() == AffectedStatus.PENDING,
                    a.isConfirmed(),
                    a.isHidden(),
                    a.getHideRequest() == HideRequest.PENDING,
                    a.getHideRequest() == HideRequest.DECLINED,
                    affected.isModerated()
                        && !a.isHidden()
                        && a.getStatus() != AffectedStatus.REJECTED
                        && a.getHideRequest() != HideRequest.PENDING,
                    a.isConfirmed() && !affected.isModerated(),
                    a.getDecidedAt() == null
                        ? ""
                        : views.display(a.getDecidedAt())
                            + (a.getDecidedBy() == null
                                ? ""
                                : " · " + a.getDecidedBy().getDisplayName())))
            .toList());
    model.addAttribute("moderated", affected.isModerated());
    return "orgs/affected";
  }

  @PostMapping("/orgs/{slug}/affected/{id}")
  String decideAffected(
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam boolean confirmed,
      RedirectAttributes redirect) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canDecideAffected(account.get(), organization));
    try {
      affected.decide(organization, id, confirmed, account.get());
      redirect.addFlashAttribute(
          "flash", confirmed ? "Potwierdzono wskazanie." : "Odrzucono wskazanie.");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug() + "/affected";
  }

  /** Wniosek do centrali o ukrycie powiązania, także potwierdzonego. */
  @PostMapping("/orgs/{slug}/affected/{id}/hide-request")
  String requestHide(
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam(required = false) String reason,
      RedirectAttributes redirect) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canDecideAffected(account.get(), organization));
    try {
      affected.requestHide(organization, id, reason);
      redirect.addFlashAttribute("flash", "Wysłano wniosek o ukrycie powiązania.");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug() + "/affected";
  }

  /** Panel załączników zespołu (R-INC-11), także zawężony do jednego incydentu. */
  @GetMapping("/orgs/{slug}/attachments")
  String attachments(
      @PathVariable String slug,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String incident,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    Organization organization = organizations.get(slug);
    AppUser user = account.get();
    AccessPolicy.require(access.canSeeAttachments(user, organization));
    Incident selected = incident.isBlank() ? null : ownIncident(organization, incident);
    String filter = selected == null ? "" : selected.getPublicId();
    Org org = header(organization, model, "attachments");
    String url = "/orgs/" + org.slug() + "/attachments";
    Page<Attachment> found =
        attachments.list(
            organization,
            selected,
            q,
            PageRequest.of(Pagers.number(page), IncidentController.PAGE_SIZE));
    model.addAttribute("pageTitle", "Załączniki · " + org.name());
    model.addAttribute("url", url);
    model.addAttribute("q", q.strip());
    model.addAttribute("filter", filter);
    model.addAttribute(
        "attachments", found.getContent().stream().map(a -> attachment(a, url, user)).toList());
    model.addAttribute("pager", Pagers.of(found, url, Map.of("q", q.strip(), "incident", filter)));
    model.addAttribute("selectedIncident", Map.of("publicId", filter));
    model.addAttribute("canAttach", selected != null && access.canAttach(user, selected));
    model.addAttribute("attachmentFormats", AttachmentFormat.extensions(","));
    model.addAttribute("attachmentMaxBytes", String.valueOf(AttachmentService.MAX_SIZE));
    return "orgs/attachments";
  }

  /** Incydent organizacji; cudzy wygląda jak nieistniejący. */
  private Incident ownIncident(Organization organization, String publicId) {
    return IncidentId.tryParse(publicId)
        .map(incidents::get)
        .filter(i -> i.getOwnerOrganization().getId().equals(organization.getId()))
        .orElseThrow(() -> new NotFoundException(publicId));
  }

  private Views.AttachmentRow attachment(Attachment attachment, String url, AppUser user) {
    return new Views.AttachmentRow(
        url + "/" + attachment.getId(),
        attachment.getFileName(),
        attachment.getFormat().name(),
        size(attachment.getSize()),
        attachment.getSha256(),
        attachment.getAuthor() == null ? null : attachment.getAuthor().getDisplayName(),
        views.display(attachment.getCreatedAt()),
        attachment.getIncident().getPublicId(),
        access.canAttach(user, attachment.getIncident()));
  }

  private static String size(long bytes) {
    if (bytes < 1024) {
      return bytes + " B";
    }
    return bytes < 1024 * 1024
        ? Math.round(bytes / 1024.0) + " kB"
        : String.format(Locale.forLanguageTag("pl"), "%.1f MB", bytes / 1024.0 / 1024.0);
  }

  @GetMapping("/orgs/{slug}/members")
  String members(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    AppUser user = account.get();
    if (!access.isMember(user, organization)) {
      throw new ForbiddenException("Zespół widzą tylko członkowie organizacji.");
    }
    Org org = header(organization, model, "members");
    boolean canManage = access.canManage(user, organization);
    model.addAttribute("pageTitle", "Zespół · " + org.name());
    model.addAttribute(
        "members",
        memberships.members(organization.getSlug()).stream()
            .map(m -> member(m, user, canManage))
            .toList());
    model.addAttribute("roles", roleOptions(MemberRole.REPORTER));
    return "orgs/members";
  }

  @PostMapping("/orgs/{slug}/members")
  String addMember(
      @PathVariable String slug,
      @RequestParam(defaultValue = "") String email,
      @RequestParam String role,
      RedirectAttributes redirect) {
    Organization organization = manageable(slug);
    try {
      Membership added = memberships.add(organization.getSlug(), email, memberRole(role));
      redirect.addFlashAttribute(
          "flash",
          "%s: %s.".formatted(added.getUser().getDisplayName(), roleLabel(added.getRole())));
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug() + "/members";
  }

  @PostMapping("/orgs/{slug}/members/{userId}/role")
  String changeMemberRole(
      @PathVariable String slug,
      @PathVariable long userId,
      @RequestParam String role,
      RedirectAttributes redirect) {
    Organization organization = manageable(slug);
    try {
      memberships.changeRole(organization.getSlug(), userId, memberRole(role));
      redirect.addFlashAttribute("flash", "Zmieniono rolę.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug() + "/members";
  }

  @PostMapping("/orgs/{slug}/members/{userId}/remove")
  String removeMember(
      @PathVariable String slug, @PathVariable long userId, RedirectAttributes redirect) {
    Organization organization = manageable(slug);
    try {
      memberships.remove(organization.getSlug(), userId);
      redirect.addFlashAttribute("flash", "Usunięto z zespołu.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/" + organization.getSlug() + "/members";
  }

  @PostMapping("/projects/{org}/{slug}")
  String describeProject(
      @PathVariable("org") String orgSlug,
      @PathVariable String slug,
      @RequestParam String name,
      @RequestParam(required = false) String repoUrl,
      RedirectAttributes redirect) {
    Project project = organizations.getProject(orgSlug, slug);
    Organization organization = manageable(orgSlug);
    try {
      organizations.describeProject(organization.getSlug(), project.getSlug(), name, repoUrl);
      redirect.addFlashAttribute("flash", "Zapisano dane projektu.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/projects/" + organization.getSlug() + "/" + project.getSlug();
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
    model.addAttribute("canManage", access.canManage(account.get(), organization));
    model.addAttribute(
        "canManageDependencies", access.canManageDependencies(account.get(), organization));
    model.addAttribute(
        "follow", SubscriptionController.project(subscriptions, account.get(), project));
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

  private Organization manageable(String slug) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canManage(account.get(), organization));
    return organization;
  }

  private Member member(Membership membership, AppUser viewer, boolean canManage) {
    AppUser user = membership.getUser();
    return new Member(
        user.getId(),
        user.getDisplayName(),
        canManage ? user.getEmail() : null,
        roleLabel(membership.getRole()),
        canManage,
        viewer != null && Objects.equals(viewer.getId(), user.getId()),
        roleOptions(membership.getRole()));
  }

  private static List<Option> roleOptions(MemberRole selected) {
    return Arrays.stream(MemberRole.values())
        .map(r -> new Option(r.name(), roleLabel(r), r == selected))
        .toList();
  }

  static String roleLabel(MemberRole role) {
    return switch (role) {
      case REPORTER -> "Zgłaszający";
      case ANALYST -> "Analityk";
      case MANAGER -> "Zarządca";
    };
  }

  private static MemberRole memberRole(String value) {
    try {
      return MemberRole.valueOf(value);
    } catch (IllegalArgumentException e) {
      throw new DomainException("Nieznana rola: " + value);
    }
  }

  private Org header(Organization organization, Model model, String activeTab) {
    Org org = org(organization, statistics.perOrganization());
    AppUser user = account.get();
    String base = "/orgs/" + org.slug();
    model.addAttribute("org", org);
    model.addAttribute("canManage", access.canManage(user, organization));
    model.addAttribute(
        "follow", SubscriptionController.organization(subscriptions, user, organization));
    List<Tab> tabs =
        new ArrayList<>(
            List.of(
                new Tab("Przegląd", base, "overview".equals(activeTab), null),
                new Tab(
                    "Grupy incydentów",
                    base + "/groups",
                    "groups".equals(activeTab),
                    organizations.groups(org.slug()).size())));
    if (access.isMember(user, organization)) {
      tabs.add(
          new Tab(
              "Zespół",
              base + "/members",
              "members".equals(activeTab),
              memberships.members(org.slug()).size()));
    }
    if (access.canSeeAttachments(user, organization)) {
      tabs.add(
          new Tab(
              "Załączniki",
              base + "/attachments",
              "attachments".equals(activeTab),
              Math.toIntExact(attachments.count(organization))));
    }
    if (access.canDecideAffected(user, organization)) {
      tabs.add(
          new Tab(
              "Wskazania",
              base + "/affected",
              "affected".equals(activeTab),
              Math.toIntExact(affected.pending(organization))));
    }
    model.addAttribute("tabs", tabs);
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

  /**
   * Wskazanie organizacji w cudzym incydencie.
   *
   * @param subject wskazany podmiot: organizacja albo jej projekt
   * @param canRequestHide czy można wnioskować do centrali o ukrycie
   * @param canWithdraw czy potwierdzenie można jeszcze wycofać (tylko poza centralą)
   * @param decision kiedy i kto zdecydował; puste, gdy decyzji nie ma
   */
  record Mention(
      long id,
      String publicId,
      String title,
      String owner,
      String subject,
      boolean pending,
      boolean confirmed,
      boolean hidden,
      boolean hideRequested,
      boolean hideDeclined,
      boolean canRequestHide,
      boolean canWithdraw,
      String decision) {}

  /**
   * Członek zespołu w widoku. Adres e-mail i przyciski zmian widzi tylko zarządca.
   *
   * @param self czy to konto oglądającego
   */
  record Member(
      long id,
      String name,
      String email,
      String role,
      boolean editable,
      boolean self,
      List<Option> roles) {}
}
