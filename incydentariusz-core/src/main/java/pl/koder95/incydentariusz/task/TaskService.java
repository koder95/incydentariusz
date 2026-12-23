package pl.koder95.incydentariusz.task;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.Membership;
import pl.koder95.incydentariusz.organization.MembershipChanged;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Zadania organizacji i przypisane do nich osoby (R-TASK-1). Podgląd musi poprzedzać {@link
 * AccessPolicy#canSeeTasks}, a zmianę {@link AccessPolicy#canManageTasks}.
 */
@Service
@Transactional
public class TaskService {

  private final TeamTaskRepository tasks;
  private final MembershipService memberships;
  private final JdbcClient jdbc;
  private final Clock clock;

  TaskService(
      TeamTaskRepository tasks, MembershipService memberships, JdbcClient jdbc, Clock clock) {
    this.tasks = tasks;
    this.memberships = memberships;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Aktywne albo zarchiwizowane zadania organizacji, alfabetycznie. */
  @Transactional(readOnly = true)
  public List<TeamTask> list(Organization organization, boolean archived) {
    return tasks.findAll(organization.getId(), archived);
  }

  /** Liczba aktywnych zadań. */
  @Transactional(readOnly = true)
  public long count(Organization organization) {
    return tasks.countByOrganizationIdAndArchivedFalse(organization.getId());
  }

  /**
   * Zwraca zadanie organizacji z krokami i osobami.
   *
   * @throws ResourceNotFoundException gdy organizacja nie ma takiego zadania
   */
  @Transactional(readOnly = true)
  public TeamTask get(Organization organization, long id) {
    return tasks
        .find(id, organization.getId())
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego zadania."));
  }

  /** Aktywne zadania przypisane do konta, we wszystkich organizacjach. */
  @Transactional(readOnly = true)
  public List<TeamTask> assigned(AppUser user) {
    return tasks.findAssigned(user.getId());
  }

  /** Czy konto ma przypisane co najmniej jedno aktywne zadanie. */
  @Transactional(readOnly = true)
  public boolean hasAssigned(AppUser user) {
    return tasks.hasAssigned(user.getId());
  }

  /**
   * Tworzy zadanie.
   *
   * @throws RuleViolationException gdy przypisana osoba nie należy do zespołu albo ma za niską rolę
   */
  public TeamTask create(Organization organization, TaskDetails details) {
    TeamTask task = new TeamTask(organization, clock.instant());
    apply(task, details);
    return tasks.save(task);
  }

  /** Zmienia zadanie na zasadach {@link #create}. Obejmuje to incydenty niezakończone. */
  public TeamTask update(Organization organization, long id, TaskDetails details) {
    TeamTask task = get(organization, id);
    apply(task, details);
    return task;
  }

  /** Archiwizuje zadanie albo je przywraca. */
  public TeamTask archive(Organization organization, long id, boolean archived) {
    TeamTask task = get(organization, id);
    task.archive(archived, clock.instant());
    return task;
  }

  /** Osoba usunięta z zespołu albo z rolą poniżej wymaganej traci przypisanie. */
  @EventListener
  public void onMembershipChanged(MembershipChanged event) {
    List<String> lost =
        Arrays.stream(MemberRole.values())
            .filter(r -> event.role() == null || !event.role().includes(r))
            .map(Enum::name)
            .toList();
    if (lost.isEmpty()) {
      return;
    }
    jdbc.sql(
            """
            delete from team_task_assignee a using team_task t
            where t.id = a.task_id and t.organization_id = :organization
              and a.user_id = :user and t.required_role in (:roles)
            """)
        .param("organization", event.organizationId())
        .param("user", event.userId())
        .param("roles", lost)
        .update();
  }

  private void apply(TeamTask task, TaskDetails details) {
    Instant now = clock.instant();
    List<AppUser> assignees = assignees(task.getOrganization(), details);
    task.describe(details.name(), details.requiredRole(), details.action(), now);
    task.assign(assignees);
    Map<Long, TeamTaskStep> current =
        task.getSteps().stream().collect(Collectors.toMap(TeamTaskStep::getId, s -> s));
    int position = 0;
    for (TaskDetails.Step step : details.steps()) {
      TeamTaskStep target;
      if (step.id() == null) {
        target = new TeamTaskStep(task);
        task.add(target);
      } else {
        target = current.remove(step.id());
        if (target == null) {
          throw new RuleViolationException(
              "Kroki zadania zmieniły się w międzyczasie. Otwórz je ponownie.");
        }
      }
      target.describe(position++, step.text(), step.action());
    }
    current.values().forEach(TeamTaskStep::remove);
  }

  private List<AppUser> assignees(Organization organization, TaskDetails details) {
    Map<Long, Membership> members =
        memberships.members(organization.getSlug()).stream()
            .collect(Collectors.toMap(m -> m.getUser().getId(), m -> m));
    return details.assignees().stream()
        .map(id -> {
          Membership member = members.get(id);
          if (member == null) {
            throw new RuleViolationException("Przypisać można tylko osoby z zespołu.");
          }
          if (!member.getRole().includes(details.requiredRole())) {
            throw new RuleViolationException(
                member.getUser().getDisplayName()
                    + " ma za niską rolę, żeby wykonywać to zadanie.");
          }
          return member.getUser();
        })
        .toList();
  }
}
