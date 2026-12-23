package pl.koder95.incydentariusz.task;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/** Zadanie zespołu: checklista wykonywana przy każdym incydencie organizacji (R-TASK-1). */
@Entity
@Table(name = "team_task")
public class TeamTask {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "organization_id", nullable = false, updatable = false)
  private Organization organization;

  @Column(nullable = false, length = 200)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(name = "required_role", nullable = false, length = 16)
  private MemberRole requiredRole;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private TaskAction action;

  @Column(nullable = false)
  private boolean archived;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @OneToMany(mappedBy = "task", cascade = CascadeType.ALL)
  private Set<TeamTaskStep> steps = new LinkedHashSet<>();

  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "team_task_assignee",
      joinColumns = @JoinColumn(name = "task_id"),
      inverseJoinColumns = @JoinColumn(name = "user_id"))
  private Set<AppUser> assignees = new LinkedHashSet<>();

  protected TeamTask() {}

  TeamTask(Organization organization, Instant now) {
    this.organization = Objects.requireNonNull(organization);
    this.createdAt = now;
    this.updatedAt = now;
  }

  void describe(String name, MemberRole requiredRole, TaskAction action, Instant now) {
    this.name = name;
    this.requiredRole = requiredRole;
    this.action = action;
    this.updatedAt = now;
  }

  void assign(Collection<AppUser> users) {
    assignees.clear();
    assignees.addAll(users);
  }

  void archive(boolean archived, Instant now) {
    this.archived = archived;
    this.updatedAt = now;
  }

  void add(TeamTaskStep step) {
    steps.add(step);
  }

  /** Wszystkie kroki razem z usuniętymi, w kolejności. */
  List<TeamTaskStep> allSteps() {
    return steps.stream()
        .sorted(
            Comparator.comparingInt(TeamTaskStep::getPosition)
                .thenComparing(
                    TeamTaskStep::getId, Comparator.nullsLast(Comparator.naturalOrder())))
        .toList();
  }

  public Long getId() {
    return id;
  }

  public Organization getOrganization() {
    return organization;
  }

  public String getName() {
    return name;
  }

  /** Najniższa rola, z którą można mieć przypisane to zadanie. */
  public MemberRole getRequiredRole() {
    return requiredRole;
  }

  /** Akcja po ukończeniu całej checklisty albo {@code null}. */
  public TaskAction getAction() {
    return action;
  }

  public boolean isArchived() {
    return archived;
  }

  /** Obecne kroki w kolejności. */
  public List<TeamTaskStep> getSteps() {
    return allSteps().stream().filter(s -> !s.isRemoved()).toList();
  }

  /** Przypisane osoby, alfabetycznie. */
  public List<AppUser> getAssignees() {
    return assignees.stream()
        .sorted(Comparator.comparing(AppUser::getDisplayName).thenComparing(AppUser::getId))
        .toList();
  }

  public boolean isAssigned(AppUser user) {
    return user != null && assignees.stream().anyMatch(a -> a.getId().equals(user.getId()));
  }
}
