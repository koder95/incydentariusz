package pl.koder95.incydentariusz.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.attachment.AttachmentFormat;
import pl.koder95.incydentariusz.attachment.AttachmentService;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.dependency.DependencyService;
import pl.koder95.incydentariusz.federation.AssignedOrganizations;
import pl.koder95.incydentariusz.federation.CentralIncidents;
import pl.koder95.incydentariusz.federation.IncidentReception;
import pl.koder95.incydentariusz.federation.IncidentRequest;
import pl.koder95.incydentariusz.federation.IncidentRequests;
import pl.koder95.incydentariusz.federation.RequestedIncidents;
import pl.koder95.incydentariusz.incident.Diagnosis;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.ErasableField;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentAffected;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.RelatedIncidents;
import pl.koder95.incydentariusz.incident.RevisionService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.WeaknessRequiredException;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.task.ChecklistService;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryNode;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.IncidentVulnerability;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.DependencyViews;
import pl.koder95.incydentariusz.web.view.DiagnosisForms;
import pl.koder95.incydentariusz.web.view.DiagnosisForms.Rejected;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.RemediationViews;
import pl.koder95.incydentariusz.web.view.RevisionViews;
import pl.koder95.incydentariusz.web.view.TaskViews;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.IncidentDetail;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Lista, szczegóły (z zakładkami CVE/CWE i raportu naprawczego), formularz i zmiany statusu. */
@Controller
@RequestMapping("/incidents")
class IncidentController {

  /** Liczba incydentów na stronie listy (R-INC-6). */
  static final int PAGE_SIZE = 50;

  private static final Map<String, String> FIELD_LABELS =
      Map.of(
          "title", "tytuł",
          "summary", "streszczenie",
          "descriptionMd", "opis",
          "impact", "wpływ",
          "rootCause", "przyczyna źródłowa",
          "recommendations", "rekomendacje",
          "severity", "ważność",
          "detectedAt", "wykrycie",
          "leakedDataNote", "uściślenie rodzaju danych");

  /** Pola dat w formularzu; niepoprawny zapis nie daje się odczytać. */
  private static final Map<String, String> DATE_LABELS =
      Map.of(
          "detectedOn", "data wykrycia",
          "detectedTime", "godzina wykrycia",
          "occurredOn", "data wystąpienia",
          "occurredTime", "godzina wystąpienia");

  private final IncydentariuszProperties properties;
  private final IncidentService incidents;
  private final OrganizationService organizations;
  private final CategoryService categories;
  private final ViewMapper views;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final Clock clock;
  private final SubscriptionService subscriptions;
  private final RemediationService remediation;
  private final RemediationViews remediationViews;
  private final DiagnosisService diagnosis;
  private final DiagnosisForms forms;
  private final RelatedIncidents related;
  private final DependencyService dependencies;
  private final RevisionService revisions;
  private final RevisionViews revisionViews;
  private final AttachmentService attachments;
  private final ChecklistService checklists;
  private final TaskViews taskViews;
  private final AssignedOrganizations assigned;
  private final IncidentReception reception;
  private final CentralIncidents centralIncidents;
  private final IncidentRequests requests;
  private final RequestedIncidents requested;

  IncidentController(
      IncidentService incidents,
      OrganizationService organizations,
      CategoryService categories,
      ViewMapper views,
      AccessPolicy access,
      CurrentAccount account,
      Clock clock,
      SubscriptionService subscriptions,
      RemediationService remediation,
      RemediationViews remediationViews,
      DiagnosisService diagnosis,
      DiagnosisForms forms,
      RelatedIncidents related,
      RevisionService revisions,
      RevisionViews revisionViews,
      DependencyService dependencies,
      AttachmentService attachments,
      ChecklistService checklists,
      TaskViews taskViews,
      AssignedOrganizations assigned,
      IncidentReception reception,
      CentralIncidents centralIncidents,
      IncidentRequests requests,
      RequestedIncidents requested,
      IncydentariuszProperties properties) {
    this.properties = properties;
    this.requests = requests;
    this.requested = requested;
    this.centralIncidents = centralIncidents;
    this.reception = reception;
    this.assigned = assigned;
    this.checklists = checklists;
    this.taskViews = taskViews;
    this.attachments = attachments;
    this.dependencies = dependencies;
    this.related = related;
    this.revisions = revisions;
    this.revisionViews = revisionViews;
    this.diagnosis = diagnosis;
    this.forms = forms;
    this.remediation = remediation;
    this.remediationViews = remediationViews;
    this.subscriptions = subscriptions;
    this.access = access;
    this.account = account;
    this.incidents = incidents;
    this.organizations = organizations;
    this.categories = categories;
    this.views = views;
    this.clock = clock;
  }

  @GetMapping
  String list(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String severity,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String org,
      @RequestParam(required = false) String group,
      @RequestParam(required = false) String project,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) String from,
      @RequestParam(required = false) String to,
      @RequestParam(required = false) String ioc,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    // Wpisany pełny identyfikator prowadzi wprost do incydentu.
    Optional<IncidentId> typed = IncidentId.tryParse(q);
    if (typed.isPresent()
        && incidents.find(typed.get()).filter(i -> access.canView(account.get(), i)).isPresent()) {
      return "redirect:/incidents/" + typed.get().format();
    }
    Severity severityFilter = parse(Severity.class, severity);
    IncidentStatus statusFilter = parse(IncidentStatus.class, status);
    if (statusFilter == IncidentStatus.DRAFT) {
      statusFilter = null;
    }
    // Grupa i projekt mają sens tylko w wybranej organizacji: obce wartości są pomijane.
    Optional<Organization> organization =
        organizations.list().stream().filter(o -> o.getSlug().equals(org)).findFirst();
    List<Option> groups =
        organization.stream()
            .flatMap(o -> organizations.groups(o.getSlug()).stream())
            .map(g ->
                new Option(
                    g.getSlug(), g.getCode() + " – " + g.getName(), g.getSlug().equals(group)))
            .toList();
    List<Option> projects =
        organization.stream()
            .flatMap(o -> organizations.projects(o.getSlug()).stream())
            .map(p -> new Option(p.getSlug(), p.getName(), p.getSlug().equals(project)))
            .toList();
    List<Option> categoryOptions = categoryOptions(categories.tree(), "", category);
    String groupFilter = selected(groups);
    String projectFilter = selected(projects);
    String categoryFilter = selected(categoryOptions);
    LocalDate fromDate = date(from);
    LocalDate toDate = date(to);
    Page<Incident> found =
        incidents.search(
            IncidentQuery.builder()
                .text(q)
                .severity(severityFilter)
                .status(statusFilter)
                .organization(blankToNull(org))
                .group(groupFilter)
                .project(projectFilter)
                .category(categoryFilter)
                .detectedBetween(
                    fromDate == null ? null : views.instant(fromDate.atStartOfDay()),
                    toDate == null ? null : views.instant(toDate.plusDays(1).atStartOfDay()))
                .ioc(ioc, access.detailsScope(account.get()))
                .build(),
            PageRequest.of(Pagers.number(page), PAGE_SIZE));
    model.addAttribute("pageTitle", "Incydenty");
    model.addAttribute("q", q == null ? "" : q);
    model.addAttribute("ioc", ioc == null ? "" : ioc);
    model.addAttribute("incidents", found.map(views::summary).getContent());
    model.addAttribute("count", found.getTotalElements());
    Severity selectedSeverity = severityFilter;
    model.addAttribute(
        "severities",
        Arrays.stream(Severity.values())
            .map(s -> new Option(s.name(), Chip.of(s).label(), s == selectedSeverity))
            .toList());
    IncidentStatus selectedStatus = statusFilter;
    model.addAttribute(
        "statuses",
        Arrays.stream(IncidentStatus.values())
            .filter(IncidentStatus::isPublic)
            .map(s -> new Option(s.name(), Chip.of(s).label(), s == selectedStatus))
            .toList());
    model.addAttribute(
        "orgOptions",
        organizations.list().stream()
            .map(o -> new Option(o.getSlug(), o.getName(), o.getSlug().equals(org)))
            .toList());
    model.addAttribute("groupOptions", groups);
    model.addAttribute("projectOptions", projects);
    model.addAttribute("categoryOptions", categoryOptions);
    model.addAttribute("from", fromDate == null ? "" : fromDate.toString());
    model.addAttribute("to", toDate == null ? "" : toDate.toString());
    Map<String, String> filters = new LinkedHashMap<>();
    filters.put("q", q);
    filters.put("ioc", ioc);
    filters.put("severity", severityFilter == null ? null : severityFilter.name());
    filters.put("status", statusFilter == null ? null : statusFilter.name());
    filters.put("org", org);
    filters.put("group", groupFilter);
    filters.put("project", projectFilter);
    filters.put("category", categoryFilter);
    filters.put("from", fromDate == null ? null : fromDate.toString());
    filters.put("to", toDate == null ? null : toDate.toString());
    model.addAttribute("pager", Pagers.of(found, "/incidents", filters));
    model.addAttribute("feedUrl", Pagers.link("/feeds/incidents.atom", filters));
    model.addAttribute("tabs", CentralIncidentController.tabs(centralIncidents, false, filters));
    List<IncidentRequests.Entry> passed =
        IncidentRequestController.visible(requests, organizations, access, account.get());
    model.addAttribute("requestsUrl", passed.isEmpty() ? null : IncidentRequestController.PATH);
    model.addAttribute("filtered", filters.values().stream().anyMatch(v -> blankToNull(v) != null));
    return "incidents/list";
  }

  static List<Option> categoryOptions(List<CategoryNode> nodes, String indent, String selected) {
    List<Option> options = new ArrayList<>();
    for (CategoryNode n : nodes) {
      options.add(new Option(n.slug(), indent + n.name(), n.slug().equals(selected)));
      options.addAll(categoryOptions(n.children(), indent + "– ", selected));
    }
    return options;
  }

  private static String selected(List<Option> options) {
    return options.stream().filter(Option::selected).map(Option::value).findFirst().orElse(null);
  }

  /** Data z pola formularza; niepoprawna jest pomijana jak każdy nieznany filtr. */
  private static LocalDate date(String value) {
    try {
      LocalDate date = value == null || value.isBlank() ? null : LocalDate.parse(value.strip());
      return date == null || date.getYear() < 1 || date.getYear() > 9998 ? null : date;
    } catch (DateTimeParseException e) {
      return null;
    }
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
    if (!hasVulnerabilitiesTab(detail)) {
      return "redirect:/incidents/" + detail.incident().publicId();
    }
    model.addAttribute("pageTitle", "CVE / CWE · " + detail.incident().publicId());
    if (!model.containsAttribute("rejectedReference")) {
      model.addAttribute("rejectedReference", "");
    }
    Incident incident = incidents.get(id(publicId));
    if (detail.remediation().canManage()) {
      model.addAttribute(
          "initialStatuses",
          List.of(
              new Option(
                  RemediationStatus.SUSPECTED.name(), RemediationStatus.SUSPECTED.label(), true),
              new Option(
                  RemediationStatus.CONFIRMED.name(), RemediationStatus.CONFIRMED.label(), false)));
      model.addAttribute(
          "projects",
          organizations.projects(incident.getOwnerOrganization().getSlug()).stream()
              .map(p -> new Option(p.getSlug(), p.getName(), false))
              .toList());
      model.addAttribute("cweSuggestions", remediation.suggestedCwes(incident));
      model.addAttribute("dependencyHints", dependencyHints(incident));
    }
    return "incidents/vulnerabilities";
  }

  /** Zależności projektów organizacji z tym samym CVE co incydent (R-DEP-2); dane zastrzeżone. */
  private List<DependencyViews.Hint> dependencyHints(Incident incident) {
    if (!access.canManageDependencies(account.get(), incident.getOwnerOrganization())) {
      return List.of();
    }
    List<String> cves =
        remediation.entries(incident).stream()
            .filter(v -> v.getCve() != null)
            .map(IncidentVulnerability::getRefId)
            .toList();
    String org = incident.getOwnerOrganization().getSlug();
    return dependencies.withCves(incident.getOwnerOrganization(), cves).stream()
        .map(v ->
            DependencyViews.hint(
                v,
                "/projects/"
                    + org
                    + "/"
                    + v.getDependency().getProject().getSlug()
                    + "/dependencies"))
        .toList();
  }

  @PostMapping("/{publicId}/vulnerabilities")
  String linkVulnerability(
      @PathVariable String publicId,
      @RequestParam String reference,
      @RequestParam(defaultValue = "SUSPECTED") String status,
      @RequestParam(required = false) String project,
      @RequestParam(required = false) String manualTitle,
      @RequestParam(required = false) String manualCvss,
      RedirectAttributes redirect) {
    IncidentId id = manageable(publicId);
    try {
      RemediationStatus initial = parse(RemediationStatus.class, status);
      if (initial == null) {
        throw new DomainException("Nieznany stan naprawy: " + status);
      }
      var link =
          remediation.link(id, reference, initial, project, manualTitle, decimal(manualCvss));
      redirect.addFlashAttribute("flash", "Podpięto " + link.getRefId() + ".");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      redirect.addFlashAttribute("rejectedReference", reference);
    }
    return "redirect:/incidents/" + id.format() + "/vulnerabilities";
  }

  @PostMapping("/{publicId}/vulnerabilities/{linkId}")
  String changeVulnerability(
      @PathVariable String publicId,
      @PathVariable long linkId,
      @RequestParam String status,
      @RequestParam(required = false) String fixedVersion,
      @RequestParam(required = false) String note,
      @RequestParam(required = false) String project,
      RedirectAttributes redirect) {
    IncidentId id = manageable(publicId);
    try {
      RemediationStatus target = parse(RemediationStatus.class, status);
      if (target == null) {
        throw new DomainException("Nieznany stan naprawy: " + status);
      }
      var link = remediation.change(id, linkId, target, fixedVersion, note, project, account.get());
      redirect.addFlashAttribute("flash", link.getRefId() + ": " + link.getStatus().label() + ".");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/incidents/" + id.format() + "/vulnerabilities";
  }

  @PostMapping("/{publicId}/vulnerabilities/{linkId}/delete")
  String unlinkVulnerability(
      @PathVariable String publicId, @PathVariable long linkId, RedirectAttributes redirect) {
    IncidentId id = manageable(publicId);
    try {
      remediation.unlink(id, linkId);
      redirect.addFlashAttribute("flash", "Odpięto wpis.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/incidents/" + id.format() + "/vulnerabilities";
  }

  @PostMapping("/{publicId}/remediation/summary")
  String saveRemediationSummary(
      @PathVariable String publicId,
      @RequestParam(required = false) String summary,
      RedirectAttributes redirect) {
    IncidentId id = manageable(publicId);
    try {
      remediation.saveSummary(id, summary);
      redirect.addFlashAttribute("flash", "Zapisano podsumowanie raportu.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/incidents/" + id.format() + "/remediation";
  }

  @PostMapping("/{publicId}/remediation/publish")
  String publishRemediation(@PathVariable String publicId, RedirectAttributes redirect) {
    IncidentId id = manageable(publicId);
    try {
      remediation.publish(id, account.get());
      redirect.addFlashAttribute(
          "flash", "Opublikowano raport naprawczy. Subskrybenci dostaną powiadomienie.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/incidents/" + id.format() + "/remediation";
  }

  /** Incydent, w którym bieżący użytkownik prowadzi naprawę CVE/CWE (inaczej 404 albo 403). */
  private IncidentId manageable(String publicId) {
    IncidentId id = id(publicId);
    AccessPolicy.require(access.canManageVulnerabilities(account.get(), visible(id)));
    return id;
  }

  static java.math.BigDecimal decimal(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    try {
      return new java.math.BigDecimal(text.strip().replace(',', '.'));
    } catch (NumberFormatException e) {
      throw new DomainException("Ocena CVSS musi być liczbą, np. 9,8.");
    }
  }

  @GetMapping("/{publicId}/remediation")
  String remediation(@PathVariable String publicId, Model model) {
    IncidentDetail detail = prepare(publicId, "remediation", model);
    if (!hasRemediationTab(detail)) {
      return "redirect:/incidents/" + detail.incident().publicId();
    }
    model.addAttribute("pageTitle", "Raport naprawczy · " + detail.incident().publicId());
    return "incidents/remediation";
  }

  /** Treść rewizji, tylko dla zespołu: mogła powstać w szkicu albo przy ukrytych szczegółach. */
  @GetMapping("/{publicId}/revisions/{number}")
  String revision(@PathVariable String publicId, @PathVariable int number, Model model) {
    Incident incident = visible(id(publicId));
    AccessPolicy.require(access.canSeeRevisions(account.get(), incident));
    String url = "/incidents/" + incident.getPublicId();
    model.addAttribute("pageTitle", "Rewizja " + number + " · " + incident.getPublicId());
    model.addAttribute("incidentUrl", url);
    model.addAttribute("revision", revisionViews.page(incident, revisions.get(incident, number)));
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Incydenty", "/incidents"),
            new Crumb(incident.getPublicId(), url),
            new Crumb("Rewizja " + number, null)));
    return "incidents/revision";
  }

  @GetMapping("/new")
  String create(@RequestParam(required = false) UUID request, Model model) {
    IncidentForm form = new IncidentForm();
    if (request != null) {
      IncidentRequestController.require(requests, organizations, access, account.get(), request);
      IncidentRequest refused =
          requests
              .refused(request)
              .orElseThrow(() -> new NotFoundException("zgłoszenie " + request));
      return form(model, correction(refused), null, null);
    }
    dates(form, clock.instant(), false, null, false);
    return form(model, form, null, null);
  }

  @PostMapping
  String save(
      @ModelAttribute("form") IncidentForm form,
      BindingResult binding,
      Model model,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    if (form.targetOrganization() != null) {
      AccessPolicy.require(access.canReport(user, organizations.get(form.targetOrganization())));
    }
    if (form.getRequest() != null) {
      IncidentRequestController.require(requests, organizations, access, user, form.getRequest());
    }
    if (binding.hasErrors()) {
      return form(model, form, null, bindingMessage(binding));
    }
    try {
      if (form.targetOrganization() != null
          && assigned.ids().contains(organizations.get(form.targetOrganization()).getId())) {
        requests.submit(
            form.targetOrganization(),
            form.targetGroup(),
            details(form),
            form.isHideDetails(),
            user,
            form.getRequest());
        redirect.addFlashAttribute(
            "flash",
            "Przekazano zgłoszenie. Numer pojawi się po przyjęciu, zwykle po kilku minutach.");
        return "redirect:" + IncidentRequestController.PATH;
      }
      Incident created =
          incidents.create(
              form.targetOrganization(),
              form.targetGroup(),
              details(form),
              form.isHideDetails(),
              user);
      if (form.getRequest() != null) {
        requests.remove(form.getRequest());
      }
      redirect.addFlashAttribute(
          "flash", "Zapisano szkic " + created.getPublicId() + ". Opublikuj go po weryfikacji.");
      return "redirect:/incidents/" + created.getPublicId();
    } catch (DomainException | ConstraintViolationException e) {
      return form(model, form, null, message(e));
    }
  }

  @GetMapping("/{publicId}/edit")
  String edit(@PathVariable String publicId, Model model) {
    Incident incident = editable(id(publicId));
    IncidentForm form = new IncidentForm();
    form.setTitle(incident.getTitle());
    form.setSummary(incident.getSummary());
    form.setDescription(incident.getDescriptionMd());
    form.setImpact(incident.getImpact());
    form.setRootCause(incident.getRootCause());
    form.setRecommendations(incident.getRecommendations());
    form.setSeverity(incident.getSeverity());
    form.setProject(incident.getProject() == null ? null : incident.getProject().getSlug());
    dates(
        form,
        incident.getDetectedAt(),
        incident.isDetectedDateOnly(),
        incident.getOccurredAt(),
        incident.isOccurredDateOnly());
    form.setCategories(incident.getCategories().stream().map(Category::getSlug).toList());
    form.setLeakedData(incident.getLeakedData().stream().toList());
    form.setLeakedDataNote(incident.getLeakedDataNote());
    form.setAffected(incident.getAffected().stream().map(IncidentAffected::getReference).toList());
    form.setHideDetails(incident.isDetailsHidden());
    return form(model, form, incident, null);
  }

  @PostMapping("/{publicId}")
  String update(
      @PathVariable String publicId,
      @ModelAttribute("form") IncidentForm form,
      BindingResult binding,
      Model model,
      RedirectAttributes redirect) {
    IncidentId id = id(publicId);
    Incident incident = editable(id);
    if (binding.hasErrors()) {
      return form(model, form, incident, bindingMessage(binding));
    }
    try {
      incidents.update(id, details(form), form.isHideDetails(), account.get());
      redirect.addFlashAttribute("flash", "Zapisano zmiany.");
      return "redirect:/incidents/" + id.format();
    } catch (DomainException | ConstraintViolationException e) {
      return form(model, form, incidents.get(id), message(e));
    }
  }

  @PostMapping("/{publicId}/status")
  String changeStatus(
      @PathVariable String publicId,
      @RequestParam String status,
      @RequestParam(required = false) String back,
      RedirectAttributes redirect) {
    IncidentId id = id(publicId);
    AccessPolicy.require(access.canChangeStatus(account.get(), visible(id)));
    IncidentStatus target = parse(IncidentStatus.class, status);
    try {
      if (target == null) {
        throw new DomainException("Nieznany status: " + status);
      }
      incidents.changeStatus(id, target, account.get());
      redirect.addFlashAttribute(
          "flash", "Status " + id.format() + ": " + Chip.of(target).label() + ".");
    } catch (WeaknessRequiredException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/incidents/" + id.format() + "/vulnerabilities";
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:" + safeBack(back, "/incidents/" + id.format());
  }

  @PostMapping("/{publicId}/delete")
  String deleteDraft(
      @PathVariable String publicId,
      @RequestParam(required = false) String back,
      RedirectAttributes redirect) {
    IncidentId id = id(publicId);
    AccessPolicy.require(access.canDeleteDraft(account.get(), visible(id)));
    try {
      incidents.deleteDraft(id);
      redirect.addFlashAttribute("flash", "Usunięto szkic " + id.format() + ".");
      return "redirect:" + safeBack(back, "/incidents");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/incidents/" + id.format();
    }
  }

  private String form(Model model, IncidentForm form, Incident editing, String error) {
    boolean isEditing = editing != null;
    model.addAttribute("form", form);
    model.addAttribute("formError", error);
    model.addAttribute("editing", isEditing);
    model.addAttribute(
        "pageTitle", isEditing ? "Edycja · " + editing.getPublicId() : "Zgłoś incydent");

    AppUser user = account.get();
    // Zgłoszenia tych organizacji przyjmuje ich instancja i to ona nadaje numery (R-FED-8).
    Set<Long> external = isEditing ? Set.of() : assigned.ids();
    model.addAttribute(
        "externalOrgs",
        external.isEmpty()
            ? null
            : organizations.list().stream()
                .filter(o -> external.contains(o.getId()) && access.canReport(user, o))
                .map(Organization::getName)
                .reduce((a, b) -> a + ", " + b)
                .orElse(null));
    List<Organization> orgs =
        isEditing
            ? List.of(editing.getOwnerOrganization())
            : organizations.list().stream().filter(o -> access.canReport(user, o)).toList();
    String year = String.valueOf(Year.now(clock).getValue());
    List<TargetOption> targets =
        isEditing
            ? List.of(
                target(editing.getOwnerOrganization(), editing.getGroup(), year, null).select(true))
            : orgs.stream()
                .flatMap(o -> targets(o, external.contains(o.getId()), year, form.getTarget()))
                .toList();
    // Wybrana wcześniej grupa mogła zniknąć albo zastąpić „dobierze jej instancja”.
    if (!isEditing && !targets.isEmpty() && targets.stream().noneMatch(TargetOption::selected)) {
      form.setTarget(targets.getFirst().value());
      targets = targets.stream().map(t -> t.select(t.value().equals(form.getTarget()))).toList();
    }
    model.addAttribute("targets", targets);
    model.addAttribute("noTargets", targets.isEmpty());
    model.addAttribute("noOrganization", orgs.isEmpty());
    model.addAttribute(
        "idPreview",
        isEditing
            ? editing.getPublicId()
            : targets.stream()
                .filter(TargetOption::selected)
                .findFirst()
                .map(t -> t.idPrefix() + "____")
                .orElse("INC-AAA-BBB-" + year + "-____"));
    model.addAttribute(
        "projectGroups",
        orgs.stream()
            .map(o ->
                new ProjectGroup(
                    o.getSlug(),
                    o.getName(),
                    organizations.projects(o.getSlug()).stream()
                        .map(p ->
                            new Option(
                                p.getSlug(), p.getName(), p.getSlug().equals(form.getProject())))
                        .toList()))
            .filter(g -> !g.projects().isEmpty())
            .toList());
    model.addAttribute(
        "severities",
        Arrays.stream(Severity.values())
            .map(s -> new Option(s.name(), Chip.of(s).label(), s == form.getSeverity()))
            .toList());
    List<AffectedChoice> affected =
        organizations.list().stream()
            .map(o -> affectedChoice(o, form.getAffected(), isEditing ? editing : null))
            .filter(c -> c.organization() != null || !c.projects().isEmpty())
            .toList();
    model.addAttribute("affectedChoices", affected);
    model.addAttribute("affectedOpen", !form.getAffected().isEmpty());
    model.addAttribute("categories", choices(categories.tree(), form.getCategories()));
    model.addAttribute(
        "leakedDataChoices",
        Arrays.stream(LeakedData.values())
            .map(d ->
                new LeakedDataChoice(
                    d.name(), d.label(), d.hint(), form.getLeakedData().contains(d)))
            .toList());
    model.addAttribute(
        "breadcrumbs",
        isEditing
            ? List.of(
                new Crumb("Incydenty", "/incidents"),
                new Crumb(editing.getPublicId(), "/incidents/" + editing.getPublicId()),
                new Crumb("Edycja", null))
            : List.of(new Crumb("Incydenty", "/incidents"), new Crumb("Nowy", null)));
    return "incidents/form";
  }

  private Stream<TargetOption> targets(
      Organization org, boolean external, String year, String selected) {
    List<IncidentGroup> groups =
        organizations.groups(org.getSlug()).stream().filter(g -> !g.isArchived()).toList();
    if (!external) {
      return groups.stream().map(g -> target(org, g, year, selected));
    }
    if (groups.isEmpty()) {
      // Centrala nie zna jeszcze grup tej organizacji.
      String value = org.getSlug() + "/";
      return Stream.of(
          new TargetOption(
              value,
              org.getCode() + " – grupę dobierze jej instancja",
              value.equals(selected),
              "INC-" + org.getCode() + "-…-" + year + "-"));
    }
    return groups.stream()
        .map(g -> target(org, g, year, selected))
        .map(t ->
            new TargetOption(
                t.value(), t.label() + " (inna instancja)", t.selected(), t.idPrefix()));
  }

  private static TargetOption target(
      Organization org, IncidentGroup group, String year, String selected) {
    String value = org.getSlug() + "/" + group.getSlug();
    return new TargetOption(
        value,
        org.getCode() + " / " + group.getCode() + " – " + group.getName(),
        value.equals(selected),
        "INC-" + org.getCode() + "-" + group.getCode() + "-" + year + "-");
  }

  /** Organizacja-właściciel edytowanego incydentu ma tylko projekty, bo sama jest już wskazana. */
  private AffectedChoice affectedChoice(Organization o, List<String> checked, Incident editing) {
    boolean owner = editing != null && editing.getOwnerOrganization().getId().equals(o.getId());
    return new AffectedChoice(
        o.getName(),
        owner ? null : new Option(o.getSlug(), "Cała organizacja", checked.contains(o.getSlug())),
        organizations.projects(o.getSlug()).stream()
            .map(p -> {
              String value = o.getSlug() + "/" + p.getSlug();
              return new Option(value, p.getName(), checked.contains(value));
            })
            .toList());
  }

  private static List<CategoryChoice> choices(List<CategoryNode> nodes, List<String> checked) {
    return nodes.stream()
        .map(n ->
            new CategoryChoice(
                n.slug(),
                n.name(),
                n.dataLeak(),
                checked.contains(n.slug()),
                choices(n.children(), checked)))
        .toList();
  }

  private IncidentForm correction(IncidentRequest request) {
    IncidentDetails d = request.details();
    IncidentForm form = new IncidentForm();
    form.setRequest(request.id());
    form.setTarget(request.organization() + "/" + (request.group() == null ? "" : request.group()));
    form.setTitle(d.title());
    form.setSummary(d.summary());
    form.setDescription(d.descriptionMd());
    form.setImpact(d.impact());
    form.setRootCause(d.rootCause());
    form.setRecommendations(d.recommendations());
    form.setSeverity(d.severity());
    form.setProject(d.projectSlug());
    dates(form, d.detectedAt(), d.detectedDateOnly(), d.occurredAt(), d.occurredDateOnly());
    form.setCategories(List.copyOf(d.categorySlugs()));
    form.setLeakedData(List.copyOf(d.leakedData()));
    form.setLeakedDataNote(d.leakedDataNote());
    form.setAffected(List.copyOf(d.affected()));
    form.setHideDetails(request.detailsHidden());
    return form;
  }

  private IncidentDetails details(IncidentForm form) {
    if (form.getOccurredOn() == null && form.getOccurredTime() != null) {
      throw new RuleViolationException("Podaj datę wystąpienia albo usuń jego godzinę.");
    }
    return new IncidentDetails(
        form.getTitle(),
        form.getSummary(),
        form.getDescription(),
        form.getImpact(),
        form.getRootCause(),
        form.getRecommendations(),
        form.getSeverity(),
        form.getProject(),
        views.instant(form.getDetectedOn(), form.getDetectedTime()),
        views.instant(form.getOccurredOn(), form.getOccurredTime()),
        Set.copyOf(form.getCategories()),
        Set.copyOf(form.getAffected()),
        form.getLeakedData().stream().filter(Objects::nonNull).collect(Collectors.toSet()),
        form.getLeakedDataNote(),
        form.getDetectedTime() == null,
        form.getOccurredTime() == null);
  }

  private void dates(
      IncidentForm form,
      Instant detected,
      boolean detectedDateOnly,
      Instant occurred,
      boolean occurredDateOnly) {
    form.setDetectedOn(views.day(detected));
    form.setDetectedTime(detectedDateOnly ? null : views.time(detected));
    form.setOccurredOn(views.day(occurred));
    form.setOccurredTime(occurredDateOnly ? null : views.time(occurred));
  }

  private IncidentDetail prepare(String publicId, String activeTab, Model model) {
    AppUser user = account.get();
    Incident incident = visible(id(publicId));
    boolean revealed = access.canSeeDetails(user, incident);
    IncidentDetail detail;
    if (revealed) {
      RemediationViews.Remediation fix = remediationViews.of(incident, user);
      Diagnosis diagnosed = diagnosis.of(incident);
      detail =
          views.detail(
              incident,
              diagnosed,
              fix.vulnerabilities(),
              fix.report(),
              access.isMember(user, incident.getOwnerOrganization()),
              related.of(incident, access.detailsScope(user)),
              access.canSeeRevisions(user, incident)
                  ? revisionViews.forTeam(incident, revisions.latest(incident))
                  : revisionViews.forPublic(revisions.latestPublic(incident)));
      if ("overview".equals(activeTab) && access.canEdit(user, incident)) {
        Rejected rejected = (Rejected) model.getAttribute("rejected");
        String target = incident.getPublicId();
        model.addAttribute("entryForms", forms.timeline(target, diagnosed, rejected));
        model.addAttribute("iocForms", forms.iocs(target, diagnosed, rejected));
        model.addAttribute("referenceForms", forms.references(target, diagnosed, rejected));
      }
    } else {
      detail = views.withheldDetail(incident);
    }
    model.addAttribute("detailsWithheld", !revealed);
    model.addAttribute("detailsHiddenPublicly", revealed && incident.isDetailsHidden());
    String base = "/incidents/" + incident.getPublicId();
    model.addAttribute("detail", detail);
    model.addAttribute("i", detail.incident());
    model.addAttribute(
        "transitions",
        access.canChangeStatus(user, incident)
            ? incident.getStatus().allowedTransitions().stream()
                .sorted()
                .map(views::option)
                .toList()
            : List.of());
    // Etap określania słabości (R-VULN-7) widzi zespół; pozostali widzą zwykły status.
    boolean identifying =
        incident.getStatus() == IncidentStatus.PUBLISHED
            && access.isMember(user, incident.getOwnerOrganization());
    model.addAttribute("stage", identifying ? Chip.identifyingWeakness() : null);
    model.addAttribute(
        "weaknessMissing",
        access.canChangeStatus(user, incident)
            && (incident.getStatus() == IncidentStatus.PUBLISHED
                || incident.getStatus() == IncidentStatus.REJECTED)
            && detail.vulnerabilities().stream().noneMatch(v -> "CWE".equals(v.kind())));
    model.addAttribute("canEdit", access.canEdit(user, incident));
    Optional<IncidentReception.Source> source = reception.source(incident);
    // Adres panelu tylko dla zespołu: pozostali nie dowiadują się, że załączniki istnieją.
    model.addAttribute(
        "attachmentsUrl",
        access.canSeeAttachments(user, incident.getOwnerOrganization())
            ? attachmentsUrl(incident, source)
            : null);
    // Zespół dowiaduje się, że to nie jego instancja prowadzi incydent; numer zna administracja.
    model.addAttribute(
        "readOnlyHere",
        incident.isReceived() && access.isMember(user, incident.getOwnerOrganization()));
    model.addAttribute(
        "receivedFrom",
        access.canManageInformants(user)
            ? source.map(IncidentReception.Source::informant).orElse(null)
            : null);
    model.addAttribute("canAttach", access.canAttach(user, incident));
    model.addAttribute("attachmentFormats", AttachmentFormat.extensions(","));
    model.addAttribute("attachmentMaxBytes", String.valueOf(AttachmentService.MAX_SIZE));
    // Checklisty tylko dla zespołu (R-TASK-4); pozostali nie dostają ich nawet w modelu.
    model.addAttribute(
        "checklists",
        "overview".equals(activeTab) && access.canSeeTasks(user, incident.getOwnerOrganization())
            ? checklists.of(incident, user).stream()
                .map(c -> taskViews.full(c, incident.getPublicId()))
                .toList()
            : List.of());
    model.addAttribute("back", null);
    model.addAttribute("follow", SubscriptionController.incident(subscriptions, user, incident));
    // Osoba zgłaszająca w centrali nie ma tu konta, a jej nazwy centrala nie podaje.
    model.addAttribute(
        "requestedInCentral",
        access.isMember(user, incident.getOwnerOrganization()) && requested.isRequested(incident));
    model.addAttribute(
        "authorName",
        // Nazwę osoby widzi tylko zespół (R-INC-7).
        incident.getAuthor() == null || !access.isMember(user, incident.getOwnerOrganization())
            ? null
            : incident.getAuthor().getDisplayName());
    // Zablokowany incydent widzi tylko zespół, więc powód trafia do niego (R-LAW-7).
    model.addAttribute("blockReason", incident.getBlockReason());
    model.addAttribute("reportable", access.canView(null, incident));
    model.addAttribute(
        "moderation",
        access.canModerateContent(user)
            ? new Moderation(
                incident.getStatus().isPublic(),
                incident.isBlocked(),
                incident.isReceived(),
                !properties.isCentral(),
                Arrays.stream(ErasableField.values())
                    .map(f -> new Option(f.name(), f.label(), false))
                    .toList())
            : null);
    model.addAttribute("canDelete", access.canDeleteDraft(user, incident));
    model.addAttribute("isDraft", incident.getStatus() == IncidentStatus.DRAFT);
    model.addAttribute(
        "showActions",
        access.canChangeStatus(user, incident) || access.canDeleteDraft(user, incident));
    // Zakładki bez treści dla oglądającego nie są pokazywane; sama „Przegląd” też nie.
    List<Tab> tabs = new java.util.ArrayList<>();
    tabs.add(new Tab("Przegląd", base, "overview".equals(activeTab), null));
    if (hasVulnerabilitiesTab(detail)) {
      tabs.add(
          new Tab(
              "CVE / CWE",
              base + "/vulnerabilities",
              "vulnerabilities".equals(activeTab),
              detail.vulnerabilities().size()));
    }
    if (hasRemediationTab(detail)) {
      tabs.add(
          new Tab(
              "Raport naprawczy", base + "/remediation", "remediation".equals(activeTab), null));
    }
    model.addAttribute("tabs", tabs.size() > 1 ? tabs : List.of());
    model.addAttribute("showVulnerabilities", hasVulnerabilitiesTab(detail));
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Incydenty", "/incidents"),
            new Crumb(detail.incident().orgName(), "/orgs/" + detail.incident().orgSlug()),
            new Crumb(incident.getPublicId(), null)));
    return detail;
  }

  /**
   * Panel z załącznikami incydentu. Dla odebranego od informatora prowadzi pod adres jego instancji
   * z rejestru, nigdy pod adres z przysłanych danych (R-FED-9).
   */
  private String attachmentsUrl(Incident incident, Optional<IncidentReception.Source> source) {
    if (incident.isReceived()) {
      return source
          .filter(IncidentReception.Source::attachments)
          .map(s -> s.baseUrl() + AttachmentController.panel(incident))
          .orElse(null);
    }
    return attachments.hasAny(incident) ? AttachmentController.panel(incident) : null;
  }

  /**
   * Zakładka CVE/CWE ma treść: zespół prowadzi na niej naprawę, a inni widzą wpisy z opublikowanego
   * raportu.
   */
  private static boolean hasVulnerabilitiesTab(IncidentDetail detail) {
    return detail.remediation().canManage() || !detail.vulnerabilities().isEmpty();
  }

  /** Zakładka raportu ma treść dla zespołu i, po publikacji, dla wszystkich widzących szczegóły. */
  private static boolean hasRemediationTab(IncidentDetail detail) {
    return detail.remediation().canManage() || detail.remediation().published();
  }

  private static IncidentId id(String publicId) {
    return IncidentId.tryParse(publicId).orElseThrow(() -> new NotFoundException(publicId));
  }

  /**
   * Panel moderacji na stronie incydentu; tylko dla administracji.
   *
   * @param blockable czy incydent da się zablokować albo odblokować (szkicu nie)
   * @param received czy treść przysyła informator
   * @param sent czy ta instancja wysyła incydenty do centrali
   */
  record Moderation(
      boolean blockable, boolean blocked, boolean received, boolean sent, List<Option> fields) {}

  /**
   * Incydent widoczny dla bieżącego użytkownika; cudzy szkic i zablokowany udają, że ich nie ma
   * (404).
   */
  private Incident visible(IncidentId id) {
    Incident incident = incidents.get(id);
    if (!access.canView(account.get(), incident)) {
      throw new NotFoundException(id.format());
    }
    return incident;
  }

  /** Incydent, który bieżący użytkownik może edytować (inaczej 403). */
  private Incident editable(IncidentId id) {
    Incident incident = visible(id);
    AccessPolicy.require(access.canEdit(account.get(), incident));
    return incident;
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  /** Powrót tylko na ścieżkę w obrębie serwisu (bez przekierowań na obce domeny). */
  private static String safeBack(String back, String fallback) {
    return back != null && back.startsWith("/") && !back.startsWith("//") ? back : fallback;
  }

  private static String bindingMessage(BindingResult binding) {
    return "Popraw pola: "
        + binding.getFieldErrors().stream()
            .map(e ->
                DATE_LABELS.getOrDefault(
                    e.getField(), FIELD_LABELS.getOrDefault(e.getField(), e.getField())))
            .distinct()
            .collect(Collectors.joining(", "))
        + ".";
  }

  private static String message(RuntimeException e) {
    if (e instanceof ConstraintViolationException violations) {
      return "Popraw pola: "
          + violations.getConstraintViolations().stream()
              .map(IncidentController::field)
              .distinct()
              .sorted()
              .collect(Collectors.joining(", "))
          + ".";
    }
    return e.getMessage();
  }

  private static String field(ConstraintViolation<?> violation) {
    String path = violation.getPropertyPath().toString();
    String last = path.substring(path.lastIndexOf('.') + 1);
    return FIELD_LABELS.getOrDefault(last, last);
  }

  /** Grupa incydentów do wyboru w formularzu; {@code idPrefix} służy podglądowi identyfikatora. */
  record TargetOption(String value, String label, boolean selected, String idPrefix) {
    TargetOption select(boolean selected) {
      return new TargetOption(value, label, selected, idPrefix);
    }
  }

  /** Projekty jednej organizacji (grupa opcji listy wyboru). */
  record ProjectGroup(String orgSlug, String orgName, List<Option> projects) {}

  /** Kategoria z zaznaczeniem w formularzu. */
  record CategoryChoice(
      String code, String name, boolean dataLeak, boolean checked, List<CategoryChoice> children) {

    /** Grupa z zaznaczoną kategorią jest od razu rozwinięta. */
    public boolean open() {
      return checked || children.stream().anyMatch(CategoryChoice::checked);
    }
  }

  record LeakedDataChoice(String value, String label, String hint, boolean checked) {}

  /**
   * Podmioty jednej organizacji do zaznaczenia w formularzu.
   *
   * @param organization cała organizacja albo {@code null}, gdy jest właścicielem incydentu
   */
  record AffectedChoice(String name, Option organization, List<Option> projects) {}
}
