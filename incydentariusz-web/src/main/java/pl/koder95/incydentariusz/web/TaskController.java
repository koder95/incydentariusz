package pl.koder95.incydentariusz.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.task.ChecklistService;
import pl.koder95.incydentariusz.task.IncidentTasks;
import pl.koder95.incydentariusz.task.TaskAction;
import pl.koder95.incydentariusz.task.TaskDetails;
import pl.koder95.incydentariusz.task.TaskService;
import pl.koder95.incydentariusz.task.TeamTask;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.TaskViews;
import pl.koder95.incydentariusz.web.view.Views.ChecklistView;
import pl.koder95.incydentariusz.web.view.Views.Option;

/**
 * Zadania zespołu (R-TASK-1–5): panel organizacji, odhaczanie kroków i „Moje zadania”. Każda metoda
 * zaczyna od sprawdzenia uprawnień; osoby spoza zespołu dostają 403 niezależnie od tego, czy
 * zadanie istnieje.
 */
@Controller
class TaskController {

  private static final int PAGE_SIZE = 10;

  /** Puste wiersze na nowe kroki; z JavaScriptem można dodać więcej. */
  private static final int SPARE_ROWS = 3;

  private final TaskService tasks;
  private final ChecklistService checklists;
  private final IncidentService incidents;
  private final OrganizationService organizations;
  private final MembershipService memberships;
  private final OrganizationHeader headers;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final TaskViews views;

  TaskController(
      TaskService tasks,
      ChecklistService checklists,
      IncidentService incidents,
      OrganizationService organizations,
      MembershipService memberships,
      OrganizationHeader headers,
      AccessPolicy access,
      CurrentAccount account,
      TaskViews views) {
    this.tasks = tasks;
    this.checklists = checklists;
    this.incidents = incidents;
    this.organizations = organizations;
    this.memberships = memberships;
    this.headers = headers;
    this.access = access;
    this.account = account;
    this.views = views;
  }

  @GetMapping("/orgs/{slug}/tasks")
  String list(@PathVariable String slug, Model model) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canSeeTasks(account.get(), organization));
    headers.show(organization, model, "tasks");
    boolean manages = access.canManageTasks(account.get(), organization);
    model.addAttribute("pageTitle", "Zadania · " + organization.getName());
    model.addAttribute("canManageTasks", manages);
    model.addAttribute("tasks", rows(organization, false));
    model.addAttribute("archivedTasks", manages ? rows(organization, true) : List.of());
    return "orgs/tasks";
  }

  @GetMapping("/orgs/{slug}/tasks/new")
  String create(@PathVariable String slug, Model model) {
    return form(managed(slug), null, TaskForm.empty(), null, model);
  }

  @PostMapping("/orgs/{slug}/tasks")
  String create(
      @PathVariable String slug,
      @RequestParam MultiValueMap<String, String> params,
      Model model,
      RedirectAttributes redirect) {
    return save(managed(slug), null, params, model, redirect);
  }

  @GetMapping("/orgs/{slug}/tasks/{id}")
  String edit(@PathVariable String slug, @PathVariable long id, Model model) {
    Organization organization = managed(slug);
    return form(organization, id, TaskForm.of(tasks.get(organization, id)), null, model);
  }

  @PostMapping("/orgs/{slug}/tasks/{id}")
  String update(
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam MultiValueMap<String, String> params,
      Model model,
      RedirectAttributes redirect) {
    Organization organization = managed(slug);
    tasks.get(organization, id);
    return save(organization, id, params, model, redirect);
  }

  @PostMapping("/orgs/{slug}/tasks/{id}/archive")
  String archive(
      @PathVariable String slug,
      @PathVariable long id,
      @RequestParam boolean archived,
      RedirectAttributes redirect) {
    TeamTask task = tasks.archive(managed(slug), id, archived);
    redirect.addFlashAttribute(
        "flash",
        (archived ? "Zarchiwizowano zadanie „" : "Przywrócono zadanie „") + task.getName() + "”.");
    return "redirect:/orgs/" + slug + "/tasks";
  }

  /**
   * Odhacza krok albo cofa odhaczenie.
   *
   * @param version akcje widziane przez osobę odhaczającą
   * @param mine czy wrócić do „Moich zadań” z podanymi filtrami zamiast do incydentu
   */
  @PostMapping("/incidents/{publicId}/tasks/{stepId}")
  String check(
      @PathVariable String publicId,
      @PathVariable long stepId,
      @RequestParam boolean checked,
      @RequestParam(defaultValue = "") String version,
      @RequestParam(defaultValue = "false") boolean mine,
      @RequestParam(defaultValue = "") String org,
      @RequestParam(defaultValue = "") String task,
      RedirectAttributes redirect) {
    IncidentId id =
        IncidentId.tryParse(publicId).orElseThrow(() -> new NotFoundException(publicId));
    AppUser user = account.get();
    Incident incident = incidents.get(id);
    if (!access.canView(user, incident)) {
      throw new NotFoundException(publicId);
    }
    AccessPolicy.require(access.canSeeTasks(user, incident.getOwnerOrganization()));
    try {
      if (checked) {
        redirect.addFlashAttribute(
            "flash", message(checklists.check(id, stepId, version, user), id));
      } else {
        checklists.uncheck(id, stepId, user);
        redirect.addFlashAttribute("flash", "Cofnięto odhaczenie kroku.");
      }
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", id.format() + ": " + e.getMessage());
    }
    return "redirect:"
        + (mine
            ? Pagers.link("/account/tasks", Map.of("org", org, "task", task))
            : "/incidents/" + id.format() + "#checklists");
  }

  @GetMapping("/account/tasks")
  String mine(
      @RequestParam(defaultValue = "") String org,
      @RequestParam(defaultValue = "") String task,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    AppUser user = account.get();
    AccessPolicy.require(user != null);
    List<TeamTask> assigned = tasks.assigned(user);
    // Filtry spoza przypisań są pomijane.
    List<Option> orgOptions =
        assigned.stream()
            .map(TeamTask::getOrganization)
            .collect(
                Collectors.toMap(
                    Organization::getSlug,
                    Organization::getName,
                    (a, b) -> a,
                    java.util.LinkedHashMap::new))
            .entrySet()
            .stream()
            .map(e -> new Option(e.getKey(), e.getValue(), e.getKey().equals(org)))
            .toList();
    List<Option> taskOptions =
        assigned.stream()
            .map(t ->
                new Option(
                    t.getId().toString(),
                    t.getOrganization().getName() + ": " + t.getName(),
                    t.getId().toString().equals(task)))
            .toList();
    String orgFilter = selected(orgOptions);
    String taskFilter = selected(taskOptions);
    Page<IncidentTasks> found =
        checklists.mine(
            user,
            orgFilter,
            taskFilter.isEmpty() ? null : Long.valueOf(taskFilter),
            PageRequest.of(Pagers.number(page), PAGE_SIZE));
    model.addAttribute("pageTitle", "Moje zadania");
    model.addAttribute("hasTasks", !assigned.isEmpty());
    model.addAttribute("orgOptions", orgOptions);
    model.addAttribute("taskOptions", taskOptions);
    model.addAttribute("back", new Back(orgFilter, taskFilter));
    model.addAttribute("incidents", found.getContent().stream().map(this::row).toList());
    model.addAttribute(
        "pager", Pagers.of(found, "/account/tasks", Map.of("org", orgFilter, "task", taskFilter)));
    return "account/tasks";
  }

  private MyIncident row(IncidentTasks incident) {
    return new MyIncident(
        "/incidents/" + incident.publicId(),
        incident.publicId(),
        incident.title(),
        incident.organization(),
        Chip.of(incident.severity()),
        Chip.of(incident.status()),
        incident.checklists().stream().map(c -> views.todo(c, incident.publicId())).toList());
  }

  private static String message(ChecklistService.Result result, IncidentId id) {
    if (!result.checked()) {
      return "Ten krok jest już odhaczony.";
    }
    StringBuilder message = new StringBuilder("Odhaczono krok w " + id.format() + ".");
    for (TaskAction action : result.performed()) {
      message.append(
          action.target() == null
              ? " Opublikowano raport naprawczy."
              : " Nowy status: " + action.target().label() + ".");
    }
    return message.toString();
  }

  private String save(
      Organization organization,
      Long id,
      MultiValueMap<String, String> params,
      Model model,
      RedirectAttributes redirect) {
    TaskForm form = TaskForm.of(params);
    try {
      TeamTask saved =
          id == null
              ? tasks.create(organization, form.details())
              : tasks.update(organization, id, form.details());
      redirect.addFlashAttribute("flash", "Zapisano zadanie „" + saved.getName() + "”.");
      return "redirect:/orgs/" + organization.getSlug() + "/tasks";
    } catch (RuleViolationException e) {
      // Bez przekierowania, żeby wpisane kroki nie przepadły.
      return form(organization, id, form, e.getMessage(), model);
    }
  }

  private String form(
      Organization organization, Long id, TaskForm form, String error, Model model) {
    headers.show(organization, model, "tasks");
    String base = "/orgs/" + organization.getSlug() + "/tasks";
    model.addAttribute(
        "pageTitle", (id == null ? "Nowe zadanie" : "Zadanie") + " · " + organization.getName());
    model.addAttribute("isNew", id == null);
    model.addAttribute("formAction", id == null ? base : base + "/" + id);
    model.addAttribute("listUrl", base);
    model.addAttribute("formError", error);
    model.addAttribute("name", form.name());
    model.addAttribute(
        "roles",
        Arrays.stream(MemberRole.values())
            .map(r ->
                new Option(
                    r.name(), OrganizationController.roleLabel(r), r.name().equals(form.role())))
            .toList());
    model.addAttribute("actions", actions(form.action()));
    List<StepRow> rows =
        new ArrayList<>(
            form.steps().stream()
                .map(s -> new StepRow(s.id(), s.text(), actions(s.action())))
                .toList());
    StepRow blank = new StepRow("", "", actions(""));
    for (int i = 0; i < SPARE_ROWS && rows.size() < 50; i++) {
      rows.add(blank);
    }
    model.addAttribute("steps", rows);
    model.addAttribute("blankStep", blank);
    model.addAttribute(
        "people",
        memberships.members(organization.getSlug()).stream()
            .map(m ->
                new Option(
                    m.getUser().getId().toString(),
                    m.getUser().getDisplayName()
                        + " ("
                        + OrganizationController.roleLabel(m.getRole())
                        + ")",
                    form.assignees().contains(m.getUser().getId())))
            .toList());
    return "orgs/task-form";
  }

  private List<TaskRow> rows(Organization organization, boolean archived) {
    return tasks.list(organization, archived).stream()
        .map(t ->
            new TaskRow(
                "/orgs/" + organization.getSlug() + "/tasks/" + t.getId(),
                t.getName(),
                OrganizationController.roleLabel(t.getRequiredRole()),
                TaskViews.effect(t.getAction()),
                t.getAssignees().stream()
                    .map(AppUser::getDisplayName)
                    .collect(Collectors.joining(", ")),
                t.getSteps().stream()
                    .map(s -> new TaskStepRow(s.getText(), TaskViews.effect(s.getAction())))
                    .toList()))
        .toList();
  }

  private static List<Option> actions(String selected) {
    List<Option> options = new ArrayList<>();
    options.add(new Option("", "Brak akcji", selected.isEmpty()));
    for (TaskAction action : TaskAction.values()) {
      options.add(new Option(action.name(), action.effect(), action.name().equals(selected)));
    }
    return options;
  }

  private static String selected(List<Option> options) {
    return options.stream().filter(Option::selected).map(Option::value).findFirst().orElse("");
  }

  /** Organizacja, której zadaniami oglądający zarządza (inaczej 403). */
  private Organization managed(String slug) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canManageTasks(account.get(), organization));
    return organization;
  }

  /** Dane formularza w postaci tekstowej, żeby po błędzie pokazać je bez zmian. */
  private record TaskForm(
      String name, String role, String action, List<StepForm> steps, Set<Long> assignees) {

    record StepForm(String id, String text, String action) {}

    static TaskForm empty() {
      return new TaskForm("", MemberRole.ANALYST.name(), "", List.of(), Set.of());
    }

    static TaskForm of(TeamTask task) {
      return new TaskForm(
          task.getName(),
          task.getRequiredRole().name(),
          name(task.getAction()),
          task.getSteps().stream()
              .map(s -> new StepForm(s.getId().toString(), s.getText(), name(s.getAction())))
              .toList(),
          task.getAssignees().stream().map(AppUser::getId).collect(Collectors.toSet()));
    }

    static TaskForm of(MultiValueMap<String, String> params) {
      List<String> ids = params.getOrDefault("stepId", List.of());
      List<String> texts = params.getOrDefault("stepText", List.of());
      List<String> actions = params.getOrDefault("stepAction", List.of());
      List<StepForm> steps = new ArrayList<>();
      for (int i = 0; i < texts.size(); i++) {
        if (!texts.get(i).isBlank()) {
          steps.add(new StepForm(at(ids, i), texts.get(i), at(actions, i)));
        }
      }
      Set<Long> assignees = new HashSet<>();
      for (String id : params.getOrDefault("assignee", List.of())) {
        assignees.add(number(id));
      }
      assignees.removeIf(Objects::isNull);
      return new TaskForm(
          first(params, "name"), first(params, "role"), first(params, "action"), steps, assignees);
    }

    TaskDetails details() {
      return new TaskDetails(
          name,
          parse(MemberRole.class, role),
          parse(TaskAction.class, action),
          steps.stream()
              .map(s ->
                  new TaskDetails.Step(
                      number(s.id()), s.text(), parse(TaskAction.class, s.action())))
              .toList(),
          assignees);
    }

    private static String at(List<String> values, int index) {
      return index < values.size() ? values.get(index) : "";
    }

    private static String first(MultiValueMap<String, String> params, String name) {
      String value = params.getFirst(name);
      return value == null ? "" : value;
    }

    private static String name(TaskAction action) {
      return action == null ? "" : action.name();
    }

    private static Long number(String text) {
      try {
        return text.isBlank() ? null : Long.valueOf(text);
      } catch (NumberFormatException e) {
        throw new NotFoundException(text);
      }
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String text) {
      if (text.isBlank()) {
        return null;
      }
      return Arrays.stream(type.getEnumConstants())
          .filter(e -> e.name().equals(text))
          .findFirst()
          .orElseThrow(() -> new RuleViolationException("Nieznana wartość: " + text));
    }
  }

  /** Filtry „Moich zadań”, do których wraca się po odhaczeniu. */
  public record Back(String org, String task) {}

  public record StepRow(String id, String text, List<Option> actions) {}

  public record TaskStepRow(String text, String effect) {}

  public record TaskRow(
      String url,
      String name,
      String role,
      String effect,
      String assignees,
      List<TaskStepRow> steps) {}

  public record MyIncident(
      String url,
      String publicId,
      String title,
      String organization,
      Chip severity,
      Chip status,
      List<ChecklistView> checklists) {}
}
