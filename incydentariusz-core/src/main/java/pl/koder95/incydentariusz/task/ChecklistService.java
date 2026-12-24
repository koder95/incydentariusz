package pl.koder95.incydentariusz.task;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IncidentStatusChanged;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.RemediationReport;
import pl.koder95.incydentariusz.vulnerability.RemediationService;

/**
 * Checklisty incydentów (R-TASK-2, R-TASK-3) i widok „Moje zadania” (R-TASK-5). To dane zespołu
 * (R-TASK-4): odczyt checklist musi poprzedzać {@link AccessPolicy#canSeeTasks}, a wyniki nie mogą
 * trafić do publicznych stron, API ani powiadomień.
 */
@Service
@Transactional
public class ChecklistService {

  private final TeamTaskRepository tasks;
  private final IncidentService incidents;
  private final RemediationService remediation;
  private final AccessPolicy access;
  private final JdbcClient jdbc;
  private final Clock clock;

  ChecklistService(
      TeamTaskRepository tasks,
      IncidentService incidents,
      RemediationService remediation,
      AccessPolicy access,
      JdbcClient jdbc,
      Clock clock) {
    this.tasks = tasks;
    this.incidents = incidents;
    this.remediation = remediation;
    this.access = access;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * Skutek odhaczenia.
   *
   * @param checked {@code false}, gdy krok był już odhaczony i nic się nie zmieniło
   * @param performed wykonane akcje
   */
  public record Result(boolean checked, List<TaskAction> performed) {}

  private record Check(String text, String by, Instant at) {}

  /** Checklisty incydentu; w zakończonym takie, jakie były przy zakończeniu. */
  @Transactional(readOnly = true)
  public List<Checklist> of(Incident incident, AppUser viewer) {
    if (incident.isReceived()) {
      return List.of(); // Checklistę prowadzi informator.
    }
    if (incident.getStatus().isClosed()) {
      return frozen(incident);
    }
    Map<Long, Check> checks = checks(incident);
    Set<Long> performedSteps = performed(incident, "step_id");
    Set<Long> performedTasks = performed(incident, "task_id");
    boolean reportPublished = isReportPublished(incident);
    List<Checklist> result = new ArrayList<>();
    for (TeamTask task : tasks.findAll(incident.getOwnerOrganization().getId(), false)) {
      List<Checklist.Item> items =
          task.allSteps().stream()
              // Krok usunięty z zadania zostaje tam, gdzie zdążono go odhaczyć.
              .filter(s -> !s.isRemoved() || checks.containsKey(s.getId()))
              .map(s -> {
                Check check = checks.get(s.getId());
                return new Checklist.Item(
                    s.getId(),
                    check == null ? s.getText() : check.text(),
                    pending(
                        s.getAction(),
                        performedSteps.contains(s.getId()),
                        incident.getStatus(),
                        reportPublished),
                    version(s.getAction(), task.getAction()),
                    check == null ? null : check.by(),
                    check == null ? null : check.at());
              })
              .toList();
      result.add(
          new Checklist(
              task.getId(),
              task.getName(),
              task.getAssignees().stream().map(AppUser::getDisplayName).toList(),
              pending(
                  task.getAction(),
                  performedTasks.contains(task.getId()),
                  incident.getStatus(),
                  reportPublished),
              access.canCheckTask(viewer, task),
              items));
    }
    return result;
  }

  /**
   * Odhacza krok i wykonuje jego akcję, a po ostatnim kroku także akcję zadania. Wszystko dzieje
   * się w jednej transakcji z blokadą incydentu: gdy reguła odmawia, krok zostaje nieodhaczony, a
   * równoczesne kliknięcia nie wykonają akcji dwa razy.
   *
   * @param version {@link Checklist.Item#version()} z widoku; chroni przed wykonaniem akcji, której
   *     osoba odhaczająca nie widziała
   * @param actor osoba odhaczająca; akcje wykonuje z własnymi uprawnieniami
   * @throws ForbiddenException gdy osoba nie ma przypisanego zadania
   * @throws RuleViolationException gdy incydent jest zakończony albo reguła odmawia akcji
   */
  public Result check(IncidentId id, long stepId, String version, AppUser actor) {
    Incident incident = incidents.lock(id);
    TeamTask task = task(incident, stepId, actor);
    TeamTaskStep step =
        task.getSteps().stream()
            .filter(s -> s.getId() == stepId)
            .findFirst()
            .orElseThrow(() ->
                new RuleViolationException("Tego kroku nie ma już w zadaniu. Odśwież stronę."));
    if (checks(incident).containsKey(stepId)) {
      return new Result(false, List.of());
    }
    if (!version(step.getAction(), task.getAction()).equals(version)) {
      throw new RuleViolationException(
          "Akcje tego zadania zmieniły się w międzyczasie. Sprawdź je i odhacz krok ponownie.");
    }
    jdbc.sql(
            """
            insert into incident_task_check (incident_id, step_id, text, checked_by, checked_at)
            values (:incident, :step, :text, :user, :now)
            """)
        .param("incident", incident.getId())
        .param("step", stepId)
        .param("text", step.getText())
        .param("user", actor.getId())
        .param("now", now())
        .update();
    List<TaskAction> performed = new ArrayList<>();
    perform(incident, task, step, step.getAction(), actor, performed);
    Set<Long> checked = checks(incident).keySet();
    if (task.getSteps().stream().allMatch(s -> checked.contains(s.getId()))) {
      perform(incident, task, null, task.getAction(), actor, performed);
    }
    return new Result(true, performed);
  }

  /**
   * Cofa odhaczenie. Skutków akcji nie cofa.
   *
   * @throws ForbiddenException gdy osoba nie ma przypisanego zadania
   * @throws RuleViolationException gdy incydent jest zakończony
   */
  public void uncheck(IncidentId id, long stepId, AppUser actor) {
    Incident incident = incidents.lock(id);
    task(incident, stepId, actor);
    jdbc.sql("delete from incident_task_check where incident_id = :incident and step_id = :step")
        .param("incident", incident.getId())
        .param("step", stepId)
        .update();
  }

  /**
   * Nieodhaczone kroki zadań przypisanych do konta w incydentach niezakończonych: od najwyższej
   * ważności, potem od najdawniej wykrytych. Liczą się tylko organizacje, w których konto ma teraz
   * wymaganą rolę.
   *
   * @param organizationSlug tylko ta organizacja; pusty oznacza wszystkie
   * @param taskId tylko to zadanie; {@code null} oznacza wszystkie
   * @param pageable strona liczona w incydentach
   */
  @Transactional(readOnly = true)
  public Page<IncidentTasks> mine(
      AppUser user, String organizationSlug, Long taskId, Pageable pageable) {
    if (!user.isEnabled()) {
      return Page.empty(pageable);
    }
    Map<String, IncidentTasks> found = new LinkedHashMap<>();
    long[] total = {0};
    jdbc.sql(
            """
            with todo as (
              select i.id as incident_id, i.public_id, i.title, i.severity, i.status,
                o.name as organization, t.id as task_id, t.name as task_name,
                t.action as task_action, s.id as step_id, s.text, s.position,
                s.action as step_action,
                dense_rank() over (order by
                  array_position(array['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFORMATIONAL'],
                    i.severity::text),
                  i.detected_at nulls last, i.id) as n
              from team_task_assignee a
              join team_task t on t.id = a.task_id and not t.archived
              join organization o on o.id = t.organization_id
              join organization_member m on m.organization_id = o.id and m.user_id = a.user_id
                and array_position(array['REPORTER', 'ANALYST', 'MANAGER'], m.role::text)
                  >= array_position(array['REPORTER', 'ANALYST', 'MANAGER'], t.required_role::text)
              join incident i on i.owner_organization_id = o.id
                and i.status not in ('RESOLVED', 'REJECTED') and not i.received
              join team_task_step s on s.task_id = t.id and not s.removed
              where a.user_id = :user
                and (:organization = '' or o.slug = :organization)
                and (:task = 0 or t.id = :task)
                and not exists (select 1 from incident_task_check c
                  where c.incident_id = i.id and c.step_id = s.id)
            )
            select todo.*, (select max(n) from todo) as total,
              exists (select 1 from remediation_report r where r.incident_id = todo.incident_id
                and r.published_at is not null) as report_published,
              exists (select 1 from incident_task_action p where p.incident_id = todo.incident_id
                and p.step_id = todo.step_id) as step_performed,
              exists (select 1 from incident_task_action p where p.incident_id = todo.incident_id
                and p.task_id = todo.task_id and p.step_id is null) as task_performed
            from todo where n > :from and n <= :to
            order by n, lower(task_name), task_id, position, step_id
            """)
        .param("user", user.getId())
        .param("organization", organizationSlug == null ? "" : organizationSlug)
        .param("task", taskId == null ? 0L : taskId)
        .param("from", pageable.getOffset())
        .param("to", pageable.getOffset() + pageable.getPageSize())
        .query(row -> {
          total[0] = row.getLong("total");
          addTodo(found, row);
        });
    return new PageImpl<>(List.copyOf(found.values()), pageable, total[0]);
  }

  /** Zakończenie incydentu utrwala jego checklisty, a ponowne otwarcie przywraca bieżące. */
  @EventListener
  public void onStatusChanged(IncidentStatusChanged event) {
    if (event.previous().isClosed() || event.current().isClosed()) {
      jdbc.sql("delete from incident_task_frozen_step where incident_id = :incident")
          .param("incident", event.incidentId())
          .update();
    }
    if (event.current().isClosed()) {
      jdbc.sql(
              """
              insert into incident_task_frozen_step
                (incident_id, step_id, task_id, task_name, position, text)
              select i.id, s.id, t.id, t.name, s.position, coalesce(c.text, s.text)
              from incident i
              join team_task t on t.organization_id = i.owner_organization_id and not t.archived
              join team_task_step s on s.task_id = t.id
              left join incident_task_check c on c.incident_id = i.id and c.step_id = s.id
              where i.id = :incident and (not s.removed or c.step_id is not null)
              """)
          .param("incident", event.incidentId())
          .update();
    }
  }

  private void addTodo(Map<String, IncidentTasks> found, ResultSet row) throws SQLException {
    IncidentStatus status = IncidentStatus.valueOf(row.getString("status"));
    String publicId = row.getString("public_id");
    IncidentTasks incident = found.get(publicId);
    if (incident == null) {
      incident =
          new IncidentTasks(
              publicId,
              row.getString("title"),
              Severity.valueOf(row.getString("severity")),
              status,
              row.getString("organization"),
              new ArrayList<>());
      found.put(publicId, incident);
    }
    boolean reportPublished = row.getBoolean("report_published");
    TaskAction taskAction = action(row.getString("task_action"));
    TaskAction stepAction = action(row.getString("step_action"));
    long taskId = row.getLong("task_id");
    List<Checklist> checklists = incident.checklists();
    if (checklists.isEmpty() || checklists.getLast().taskId() != taskId) {
      checklists.add(
          new Checklist(
              taskId,
              row.getString("task_name"),
              List.of(),
              pending(taskAction, row.getBoolean("task_performed"), status, reportPublished),
              true,
              new ArrayList<>()));
    }
    checklists
        .getLast()
        .items()
        .add(
            new Checklist.Item(
                row.getLong("step_id"),
                row.getString("text"),
                pending(stepAction, row.getBoolean("step_performed"), status, reportPublished),
                version(stepAction, taskAction),
                null,
                null));
  }

  private List<Checklist> frozen(Incident incident) {
    Map<Long, Check> checks = checks(incident);
    Map<Long, Checklist> result = new LinkedHashMap<>();
    jdbc.sql(
            """
            select task_id, task_name, step_id, text from incident_task_frozen_step
            where incident_id = :incident
            order by lower(task_name), task_id, position, step_id
            """)
        .param("incident", incident.getId())
        .query(row -> {
          long taskId = row.getLong("task_id");
          Checklist checklist = result.get(taskId);
          if (checklist == null) {
            checklist =
                new Checklist(
                    taskId, row.getString("task_name"), List.of(), null, false, new ArrayList<>());
            result.put(taskId, checklist);
          }
          Check check = checks.get(row.getLong("step_id"));
          checklist
              .items()
              .add(
                  new Checklist.Item(
                      row.getLong("step_id"),
                      row.getString("text"),
                      null,
                      "",
                      check == null ? null : check.by(),
                      check == null ? null : check.at()));
        });
    return List.copyOf(result.values());
  }

  /** Zadanie kroku, który osoba może odhaczać w tym incydencie. */
  private TeamTask task(Incident incident, long stepId, AppUser actor) {
    if (incident.isReceived()) {
      throw new RuleViolationException(
          "Checklistę tego incydentu prowadzi inna instancja serwisu.");
    }
    TeamTask task =
        tasks
            .findByStep(stepId, incident.getOwnerOrganization().getId())
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego kroku."));
    AccessPolicy.require(access.canCheckTask(actor, task));
    if (incident.getStatus().isClosed()) {
      throw new RuleViolationException(
          "Incydent jest zakończony, więc jego checklisty już się nie zmieniają.");
    }
    if (task.isArchived()) {
      throw new RuleViolationException("To zadanie jest zarchiwizowane.");
    }
    return task;
  }

  /** Wykonuje akcję tą samą drogą co ręcznie, najwyżej raz w incydencie. */
  private void perform(
      Incident incident,
      TeamTask task,
      TeamTaskStep step,
      TaskAction action,
      AppUser actor,
      List<TaskAction> performed) {
    boolean before =
        step == null
            ? performed(incident, "task_id").contains(task.getId())
            : performed(incident, "step_id").contains(step.getId());
    if (pending(action, before, incident.getStatus(), isReportPublished(incident)) == null) {
      return;
    }
    if (action == TaskAction.PUBLISH_REPORT) {
      AccessPolicy.require(access.canManageVulnerabilities(actor, incident));
      remediation.publish(incident.getIncidentId(), actor);
    } else {
      AccessPolicy.require(access.canChangeStatus(actor, incident));
      incidents.changeStatus(incident.getIncidentId(), action.target(), actor);
    }
    jdbc.sql(
            """
            insert into incident_task_action (incident_id, task_id, step_id, performed_at)
            values (:incident, :task, :step, :now)
            """)
        .param("incident", incident.getId())
        .param("task", task.getId())
        .param("step", step == null ? null : step.getId(), java.sql.Types.BIGINT)
        .param("now", now())
        .update();
    performed.add(action);
  }

  /** Akcja, która jeszcze coś zmieni, albo {@code null}. */
  private static TaskAction pending(
      TaskAction action, boolean performed, IncidentStatus status, boolean reportPublished) {
    return action == null || performed || action.isReached(status, reportPublished) ? null : action;
  }

  private static String version(TaskAction step, TaskAction task) {
    return (step == null ? "" : step.name()) + "/" + (task == null ? "" : task.name());
  }

  private static TaskAction action(String name) {
    return name == null ? null : TaskAction.valueOf(name);
  }

  private boolean isReportPublished(Incident incident) {
    return remediation.report(incident).filter(RemediationReport::isPublished).isPresent();
  }

  private Map<Long, Check> checks(Incident incident) {
    Map<Long, Check> checks = new HashMap<>();
    jdbc.sql(
            """
            select c.step_id, c.text, c.checked_at, u.display_name
            from incident_task_check c left join app_user u on u.id = c.checked_by
            where c.incident_id = :incident
            """)
        .param("incident", incident.getId())
        .query(row -> {
          checks.put(
              row.getLong("step_id"),
              new Check(
                  row.getString("text"),
                  row.getString("display_name"),
                  row.getObject("checked_at", OffsetDateTime.class).toInstant()));
        });
    return checks;
  }

  /** Wykonane akcje: kroków ({@code step_id}) albo całych zadań ({@code task_id}). */
  private Set<Long> performed(Incident incident, String column) {
    String sql =
        "step_id".equals(column)
            ? "select step_id from incident_task_action"
                + " where incident_id = :incident and step_id is not null"
            : "select task_id from incident_task_action"
                + " where incident_id = :incident and step_id is null";
    return jdbc.sql(sql).param("incident", incident.getId()).query(Long.class).list().stream()
        .collect(Collectors.toSet());
  }

  private OffsetDateTime now() {
    return clock.instant().atOffset(ZoneOffset.UTC);
  }
}
