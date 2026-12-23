package pl.koder95.incydentariusz.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class ChecklistServiceIT {

  @Autowired TaskService tasks;
  @Autowired ChecklistService checklists;
  @Autowired IncidentService incidents;
  @Autowired RemediationService remediation;
  @Autowired OrganizationService organizations;
  @Autowired MembershipService memberships;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  AppUser manager;
  AppUser first;
  AppUser second;
  Organization organization;
  IncidentId id;

  @BeforeEach
  void setUp() {
    jdbc.sql(
            "insert into cwe_entry (cwe_id, name, imported_at) values ('CWE-79', 'XSS', now())"
                + " on conflict do nothing")
        .update();
    manager = TestData.user(users, Role.READER);
    organization = organizations.create(uniqueSlug(), "Z zadaniami", manager);
    organizations.createGroup(organization.getSlug(), "web", "Aplikacje webowe", null);
    first = member(MemberRole.ANALYST);
    second = member(MemberRole.ANALYST);
    id = draft(Severity.HIGH, 1);
  }

  @Test
  void actionFollowsTheSameRulesAsManualChange() {
    TeamTask task =
        create(null, step("Zbierz logi", null), step("Zacznij analizę", TaskAction.INVESTIGATE));
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, manager);
    assertThat(checklist().items())
        .extracting(Checklist.Item::effect)
        .containsExactly(null, TaskAction.INVESTIGATE);

    // Bez CWE reguła R-VULN-7 odmawia, a krok zostaje nieodhaczony.
    assertThatThrownBy(() -> check(task, 1, first))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("CWE");
    assertThat(checklist().done()).isZero();
    assertThat(status()).isEqualTo(IncidentStatus.PUBLISHED);

    linkCwe();
    assertThat(check(task, 1, first).performed()).containsExactly(TaskAction.INVESTIGATE);
    assertThat(status()).isEqualTo(IncidentStatus.INVESTIGATING);
    Checklist.Item item = checklist().items().get(1);
    assertThat(item.checked()).isTrue();
    assertThat(item.checkedBy()).isEqualTo(first.getDisplayName());
    assertThat(item.effect()).isNull();

    // Druga osoba widzi wspólny stan i może go cofnąć; status zostaje.
    assertThat(check(task, 1, second).checked()).isFalse();
    checklists.uncheck(id, stepId(task, 1), second);
    assertThat(checklist().done()).isZero();
    assertThat(status()).isEqualTo(IncidentStatus.INVESTIGATING);
  }

  @Test
  void onlyAssignedPeopleAndAdministratorCheck() {
    TeamTask task = create(null, step("Zbierz logi", null));
    AppUser unassigned = member(MemberRole.ANALYST);
    for (AppUser refused : List.of(unassigned, manager, TestData.user(users, Role.READER))) {
      assertThatThrownBy(() -> check(task, 0, refused)).isInstanceOf(ForbiddenException.class);
    }
    AppUser admin = TestData.user(users, Role.ADMIN);
    assertThat(check(task, 0, admin).checked()).isTrue();
    assertThatThrownBy(() -> checklists.uncheck(id, stepId(task, 0), unassigned))
        .isInstanceOf(ForbiddenException.class);
    assertThat(checklist().done()).isEqualTo(1);

    // Krok zadania innej organizacji nie istnieje w tym incydencie.
    Organization other = organizations.create(uniqueSlug(), "Inna", manager);
    TeamTask foreign =
        tasks.create(
            other,
            new TaskDetails("Obce", MemberRole.REPORTER, null, List.of(step("x", null)), Set.of()));
    assertThatThrownBy(() -> check(foreign, 0, admin))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void actionRunsOnceAndNeverMovesIncidentBack() {
    TeamTask task =
        create(null, step("Analiza", TaskAction.INVESTIGATE), step("Ulga", TaskAction.MITIGATE));
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, manager);
    linkCwe();
    incidents.changeStatus(id, IncidentStatus.MITIGATED, manager);
    // Spóźnione odhaczenie nie cofa do „W analizie”.
    assertThat(check(task, 0, first).performed()).isEmpty();
    assertThat(status()).isEqualTo(IncidentStatus.MITIGATED);

    // Wykonana akcja nie powtarza się, nawet gdy zespół wrócił do wcześniejszego etapu.
    incidents.changeStatus(id, IncidentStatus.INVESTIGATING, manager);
    assertThat(check(task, 1, first).performed()).containsExactly(TaskAction.MITIGATE);
    incidents.changeStatus(id, IncidentStatus.INVESTIGATING, manager);
    checklists.uncheck(id, stepId(task, 1), first);
    assertThat(checklist().items().get(1).effect()).isNull();
    assertThat(check(task, 1, first).performed()).isEmpty();
    assertThat(status()).isEqualTo(IncidentStatus.INVESTIGATING);
  }

  @Test
  void finishedIncidentKeepsItsChecklist() {
    TeamTask task = create(TaskAction.RESOLVE, step("Pierwszy", null), step("Drugi", null));
    publishWithCwe();
    check(task, 0, first);
    assertThat(checklist().effect()).isEqualTo(TaskAction.RESOLVE);
    assertThat(check(task, 1, second).performed()).containsExactly(TaskAction.RESOLVE);
    assertThat(status()).isEqualTo(IncidentStatus.RESOLVED);

    assertThatThrownBy(() -> checklists.uncheck(id, stepId(task, 0), first))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> check(task, 0, first)).isInstanceOf(RuleViolationException.class);
    update(task, step(task, 0, "Zmieniony"), step("Nowy", null));
    tasks.archive(organization, task.getId(), true);
    assertThat(texts()).containsExactly("Pierwszy", "Drugi");
    assertThat(checklist().done()).isEqualTo(2);
    assertThat(checklist().canCheck()).isFalse();
    assertThat(status()).isEqualTo(IncidentStatus.RESOLVED);

    // Ponowne otwarcie wraca do bieżącego zadania; odhaczone kroki zachowują dawną treść.
    tasks.archive(organization, task.getId(), false);
    incidents.changeStatus(id, IncidentStatus.INVESTIGATING, manager);
    assertThat(texts()).containsExactlyInAnyOrder("Pierwszy", "Drugi", "Nowy");
    assertThat(check(tasks.get(organization, task.getId()), 1, first).performed()).isEmpty();
    assertThat(status()).isEqualTo(IncidentStatus.INVESTIGATING);
  }

  @Test
  void publishesReportOnlyWhenRulesAllow() {
    TeamTask task = create(null, step("Raport", TaskAction.PUBLISH_REPORT));
    publishWithCwe();
    assertThatThrownBy(() -> check(task, 0, first)).isInstanceOf(RuleViolationException.class);
    assertThat(checklist().done()).isZero();

    long link = remediation.entries(incidents.get(id)).getFirst().getId();
    remediation.change(id, link, RemediationStatus.CONFIRMED, null, null, null, manager);
    incidents.changeStatus(id, IncidentStatus.MITIGATED, manager);
    remediation.saveSummary(id, "Załatano.");
    assertThat(checklist().items().getFirst().effect()).isEqualTo(TaskAction.PUBLISH_REPORT);
    assertThat(check(task, 0, first).performed()).containsExactly(TaskAction.PUBLISH_REPORT);
    assertThat(remediation.report(incidents.get(id)))
        .hasValueSatisfying(r -> assertThat(r.isPublished()).isTrue());
  }

  @Test
  void changedActionHasToBeSeenBeforeChecking() {
    TeamTask task = create(null, step("Krok", null));
    String seen = checklist().items().getFirst().version();
    update(task, step(task, 0, "Krok", TaskAction.PUBLISH));
    assertThatThrownBy(() -> checklists.check(id, stepId(task, 0), seen, first))
        .isInstanceOf(RuleViolationException.class);
    assertThat(status()).isEqualTo(IncidentStatus.DRAFT);
    assertThat(check(task, 0, first).performed()).containsExactly(TaskAction.PUBLISH);
  }

  @Test
  void simultaneousChecksPerformActionOnce() throws Exception {
    TeamTask task = create(null, step("Publikuj", TaskAction.PUBLISH));
    String version = checklist().items().getFirst().version();
    long step = stepId(task, 0);
    Callable<ChecklistService.Result> click = () -> checklists.check(id, step, version, first);
    try (var pool = Executors.newFixedThreadPool(4)) {
      int performed = 0;
      for (var result : pool.invokeAll(List.of(click, click, click, click))) {
        performed += result.get().performed().size();
      }
      assertThat(performed).isEqualTo(1);
    }
    assertThat(status()).isEqualTo(IncidentStatus.PUBLISHED);
  }

  @Test
  void myTasksShowOnlyOwnOpenSteps() {
    TeamTask task = create(null, step("A", null), step("B", null));
    tasks.create(
        organization,
        new TaskDetails(
            "Cudze", MemberRole.ANALYST, null, List.of(step("C", null)), Set.of(second.getId())));
    IncidentId older = draft(Severity.HIGH, 5);
    IncidentId critical = draft(Severity.CRITICAL, 0);
    assertThat(mine(first))
        .extracting(IncidentTasks::publicId)
        .containsExactly(critical.format(), older.format(), id.format());
    assertThat(mine(first).getFirst().checklists())
        .singleElement()
        .satisfies(c -> assertThat(c.items()).extracting("text").containsExactly("A", "B"));
    var secondPage = checklists.mine(first, null, null, PageRequest.of(1, 2));
    assertThat(secondPage.getTotalElements()).isEqualTo(3);
    assertThat(secondPage.getContent())
        .extracting(IncidentTasks::publicId)
        .containsExactly(id.format());

    // Krok odhaczony przez inną osobę znika, a zakończony incydent wypada z listy.
    check(task, 0, second);
    assertThat(mine(first).getLast().checklists().getFirst().items())
        .extracting("text")
        .containsExactly("B");
    check(task, 1, second);
    assertThat(mine(first)).extracting(IncidentTasks::publicId).doesNotContain(id.format());
    incidents.changeStatus(older, IncidentStatus.PUBLISHED, manager);
    incidents.changeStatus(older, IncidentStatus.REJECTED, manager);
    assertThat(mine(first)).extracting(IncidentTasks::publicId).containsExactly(critical.format());

    assertThat(checklists.mine(second, organization.getSlug(), task.getId(), page()))
        .allSatisfy(i -> assertThat(i.checklists()).extracting("name").containsExactly("Analiza"));
    assertThat(checklists.mine(first, "inna", null, page())).isEmpty();
    assertThat(mine(manager)).isEmpty();
  }

  @Test
  void leavingTheTeamOrLosingTheRoleRemovesAssignment() {
    TeamTask task = create(null, step("A", null));
    assertThat(tasks.hasAssigned(first)).isTrue();
    memberships.changeRole(organization.getSlug(), first.getId(), MemberRole.MANAGER);
    assertThat(tasks.hasAssigned(first)).isTrue();
    memberships.changeRole(organization.getSlug(), first.getId(), MemberRole.REPORTER);
    memberships.remove(organization.getSlug(), second.getId());
    for (AppUser lost : List.of(first, second)) {
      assertThat(tasks.hasAssigned(lost)).isFalse();
      assertThat(mine(lost)).isEmpty();
      assertThatThrownBy(() -> check(task, 0, lost)).isInstanceOf(ForbiddenException.class);
    }
    // Powrót do zespołu nie przywraca przypisania.
    memberships.add(organization.getSlug(), second.getEmail(), MemberRole.ANALYST);
    assertThat(tasks.hasAssigned(second)).isFalse();
  }

  @Test
  void rejectsInvalidTasks() {
    AppUser reporter = member(MemberRole.REPORTER);
    for (Long person : List.of(reporter.getId(), TestData.user(users, Role.READER).getId())) {
      TaskDetails details =
          new TaskDetails("X", MemberRole.ANALYST, null, List.of(step("A", null)), Set.of(person));
      assertThatThrownBy(() -> tasks.create(organization, details))
          .isInstanceOf(RuleViolationException.class);
    }
    assertThatThrownBy(() ->
            new TaskDetails(
                "X", MemberRole.REPORTER, null, List.of(step("A", TaskAction.PUBLISH)), Set.of()))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() ->
            new TaskDetails("X", MemberRole.REPORTER, null, List.of(step(" ", null)), Set.of()))
        .isInstanceOf(RuleViolationException.class);
    assertThat(tasks.count(organization)).isZero();
  }

  private TeamTask create(TaskAction action, TaskDetails.Step... steps) {
    return tasks.create(organization, details(action, steps));
  }

  private void update(TeamTask task, TaskDetails.Step... steps) {
    tasks.update(organization, task.getId(), details(task.getAction(), steps));
  }

  private TaskDetails details(TaskAction action, TaskDetails.Step... steps) {
    return new TaskDetails(
        "Analiza",
        MemberRole.ANALYST,
        action,
        Arrays.asList(steps),
        Set.of(first.getId(), second.getId()));
  }

  private static TaskDetails.Step step(String text, TaskAction action) {
    return new TaskDetails.Step(null, text, action);
  }

  private TaskDetails.Step step(TeamTask task, int index, String text) {
    return step(task, index, text, null);
  }

  private TaskDetails.Step step(TeamTask task, int index, String text, TaskAction action) {
    return new TaskDetails.Step(stepId(task, index), text, action);
  }

  private static long stepId(TeamTask task, int index) {
    return task.getSteps().get(index).getId();
  }

  /** Odhacza krok tak, jak zrobi to strona pokazująca bieżące akcje. */
  private ChecklistService.Result check(TeamTask task, int index, AppUser actor) {
    long step = stepId(task, index);
    String version =
        checklists.of(incidents.get(id), actor).stream()
            .flatMap(c -> c.items().stream())
            .filter(i -> i.stepId() == step)
            .map(Checklist.Item::version)
            .findFirst()
            .orElse("");
    return checklists.check(id, step, version, actor);
  }

  private Checklist checklist() {
    return checklists.of(incidents.get(id), first).getFirst();
  }

  private List<String> texts() {
    return checklist().items().stream().map(Checklist.Item::text).toList();
  }

  private IncidentStatus status() {
    return incidents.get(id).getStatus();
  }

  private List<IncidentTasks> mine(AppUser user) {
    return checklists.mine(user, null, null, page()).getContent();
  }

  private static PageRequest page() {
    return PageRequest.of(0, 10);
  }

  private void linkCwe() {
    remediation.link(id, "CWE-79", RemediationStatus.SUSPECTED, null, null, null);
  }

  private void publishWithCwe() {
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, manager);
    linkCwe();
  }

  private AppUser member(MemberRole role) {
    AppUser user = TestData.user(users, Role.READER);
    user.verifyEmail(Instant.now());
    users.save(user);
    memberships.add(organization.getSlug(), user.getEmail(), role);
    return user;
  }

  /** Szkic wykryty podaną liczbę dni temu. */
  private IncidentId draft(Severity severity, int daysAgo) {
    return incidents
        .create(
            organization.getSlug(),
            "web",
            new IncidentDetails(
                "Z checklistą",
                null,
                null,
                severity,
                null,
                Instant.now().minus(Duration.ofDays(daysAgo)),
                null,
                Set.of()),
            manager)
        .getIncidentId();
  }
}
