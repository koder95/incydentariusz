package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class IncidentServiceIT {

  @Autowired IncidentService incidents;
  @Autowired RemediationService remediation;
  @Autowired IncidentIdGenerator idGenerator;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;
  @Autowired TransactionTemplate transactions;

  AppUser analyst;
  String org;
  int year;

  @BeforeEach
  void setUp() {
    analyst = TestData.user(users, Role.READER);
    org = uniqueSlug();
    organizations.create(org, "Organizacja testowa", analyst);
    organizations.createGroup(org, "web", "Aplikacje webowe", null);
    organizations.createGroup(org, "ops", "Operacje", null);
    year = Year.now().getValue();
  }

  @Test
  void numbersRunSeparatelyPerGroup() {
    Incident first = incidents.create(org, "web", details("Pierwszy"), analyst);
    Incident second = incidents.create(org, "WEB", details("Drugi"), analyst);
    Incident other = incidents.create(org, "ops", details("Inna grupa"), analyst);

    String code = org.toUpperCase();
    assertThat(first.getPublicId()).isEqualTo("INC-%s-WEB-%d-0001".formatted(code, year));
    assertThat(second.getPublicId()).isEqualTo("INC-%s-WEB-%d-0002".formatted(code, year));
    assertThat(other.getPublicId()).isEqualTo("INC-%s-OPS-%d-0001".formatted(code, year));
    assertThat(first.getStatus()).isEqualTo(IncidentStatus.DRAFT);
  }

  @Test
  void numbersRunSeparatelyPerYear() {
    IncidentGroup group = organizations.getGroup(org, "web");
    List<Integer> numbers =
        transactions.execute(tx ->
            List.of(
                idGenerator.next(group, 2024).number(),
                idGenerator.next(group, 2024).number(),
                idGenerator.next(group, 2025).number()));
    assertThat(numbers).containsExactly(1, 2, 1);
  }

  @Test
  void concurrentCreationYieldsConsecutiveUniqueNumbers() throws Exception {
    int threads = 8;
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Integer>> results = new ArrayList<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      for (int i = 0; i < threads; i++) {
        int n = i;
        results.add(
            executor.submit(() -> {
              start.await();
              return incidents
                  .create(org, "web", details("Równoległy " + n), analyst)
                  .getIncidentId()
                  .number();
            }));
      }
      start.countDown();
      List<Integer> numbers = new ArrayList<>();
      for (Future<Integer> result : results) {
        numbers.add(result.get());
      }
      assertThat(numbers)
          .containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, threads).boxed().toList());
    }
  }

  @Test
  void archivedGroupRejectsNewIncidents() {
    organizations.archiveGroup(org, "ops");
    assertThatThrownBy(() -> incidents.create(org, "ops", details("Za późno"), analyst))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zarchiwizowana");
  }

  @Test
  void projectMustBelongToTheOrganization() {
    String otherOrg = uniqueSlug();
    organizations.create(otherOrg, "Inna", analyst);
    organizations.createProject(otherOrg, "obcy", "Obcy projekt", null);
    organizations.createProject(org, "sklep", "Sklep", null);

    assertThatThrownBy(
            () -> incidents.create(org, "web", details("Obcy", "obcy", Set.of()), analyst))
        .isInstanceOf(ResourceNotFoundException.class);
    Incident ok = incidents.create(org, "web", details("Swój", "sklep", Set.of()), analyst);
    assertThat(incidents.get(ok.getIncidentId()).getProject().getName()).isEqualTo("Sklep");
  }

  @Test
  void unknownCategoryIsRejected() {
    assertThatThrownBy(
            () -> incidents.create(org, "web", details("X", null, Set.of("nie-ma")), analyst))
        .isInstanceOf(ResourceNotFoundException.class)
        .hasMessageContaining("nie-ma");
  }

  @Test
  void detailsAreValidated() {
    IncidentDetails blankTitle =
        new IncidentDetails(" ", null, null, Severity.LOW, null, Instant.now(), null, null);
    assertThatThrownBy(() -> incidents.create(org, "web", blankTitle, analyst))
        .isInstanceOf(ConstraintViolationException.class);

    Instant now = Instant.now();
    IncidentDetails occurredAfterDetection =
        new IncidentDetails("Czas", null, null, Severity.LOW, null, now, now.plusSeconds(60), null);
    assertThatThrownBy(() -> incidents.create(org, "web", occurredAfterDetection, analyst))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void datesWithoutTimeAreComparedByDay() {
    Instant noon = Instant.parse("2026-03-07T11:00:00Z");
    Instant evening = Instant.parse("2026-03-07T22:10:00Z");
    Instant nextDay = Instant.parse("2026-03-07T23:10:00Z");
    Incident known = incidents.create(org, "web", dated(noon, true, evening, false), analyst);
    assertThat(known.isDetectedDateOnly()).isTrue();
    assertThat(known.isOccurredDateOnly()).isFalse();
    incidents.create(org, "web", dated(noon.minusSeconds(7200), false, noon, true), analyst);
    for (IncidentDetails wrong :
        List.of(dated(noon, true, nextDay, false), dated(noon, false, evening, false))) {
      assertThatThrownBy(() -> incidents.create(org, "web", wrong, analyst))
          .isInstanceOf(RuleViolationException.class);
      assertThatThrownBy(() -> incidents.check(org, wrong))
          .isInstanceOf(RuleViolationException.class);
    }
  }

  private static IncidentDetails dated(
      Instant detected, boolean detectedDateOnly, Instant occurred, boolean occurredDateOnly) {
    return new IncidentDetails(
        "Daty",
        null,
        null,
        null,
        null,
        null,
        Severity.LOW,
        null,
        detected,
        occurred,
        Set.of(),
        Set.of(),
        Set.of(),
        null,
        detectedDateOnly,
        occurredDateOnly);
  }

  @Test
  void statusLifecycleSetsTimestamps() {
    IncidentId id = incidents.create(org, "web", details("Cykl"), analyst).getIncidentId();

    assertThatThrownBy(() -> incidents.changeStatus(id, IncidentStatus.RESOLVED))
        .isInstanceOf(RuleViolationException.class);

    assertThat(incidents.changeStatus(id, IncidentStatus.PUBLISHED).getPublishedAt()).isNotNull();
    remediation.link(id, "CWE-20", RemediationStatus.SUSPECTED, null, null, null);
    assertThat(incidents.changeStatus(id, IncidentStatus.RESOLVED).getResolvedAt()).isNotNull();
    Incident reopened = incidents.changeStatus(id, IncidentStatus.INVESTIGATING);
    assertThat(reopened.getResolvedAt()).isNull();
    assertThat(reopened.getPublishedAt()).isNotNull();
  }

  @Test
  void onlyDraftsCanBeDeleted() {
    IncidentId draft = incidents.create(org, "web", details("Szkic"), analyst).getIncidentId();
    IncidentId published = incidents.create(org, "web", details("Jawny"), analyst).getIncidentId();
    incidents.changeStatus(published, IncidentStatus.PUBLISHED);

    incidents.deleteDraft(draft);
    assertThat(incidents.find(draft)).isEmpty();
    assertThatThrownBy(() -> incidents.deleteDraft(published))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void updateKeepsIdentityAndReplacesContent() {
    IncidentId id = incidents.create(org, "web", details("Przed"), analyst).getIncidentId();
    Incident updated =
        incidents.update(
            id, details("Po zmianie", null, Set.of("rce", "injection")), false, analyst);
    assertThat(updated.getPublicId()).isEqualTo(id.format());
    assertThat(incidents.get(id).getTitle()).isEqualTo("Po zmianie");
    assertThat(incidents.get(id).getCategories()).extracting("slug").contains("rce", "injection");
  }

  @Test
  void lookupIgnoresCase() {
    IncidentId id =
        incidents.create(org, "web", details("Wielkość liter"), analyst).getIncidentId();
    assertThat(incidents.get(IncidentId.parse(id.format().toLowerCase())).getTitle())
        .isEqualTo("Wielkość liter");
  }

  @Test
  void searchCombinesFullTextAndFilters() {
    Incident leak =
        publish(
            incidents.create(
                org,
                "web",
                new IncidentDetails(
                    "Wyciek bazy klientów",
                    "Zrzut tabeli zeppelin trafił do sieci",
                    null,
                    Severity.CRITICAL,
                    null,
                    Instant.now().minus(2, ChronoUnit.DAYS),
                    null,
                    Set.of("cred-leak")),
                analyst));
    Incident outage =
        publish(
            incidents.create(
                org,
                "ops",
                new IncidentDetails(
                    "Awaria DNS",
                    null,
                    "Atak **zeppelin** na resolver",
                    Severity.LOW,
                    null,
                    Instant.now(),
                    null,
                    Set.of()),
                analyst));
    incidents.create(org, "web", details("Szkic o zeppelin"), analyst);

    assertThat(search(IncidentQuery.builder().text("zeppelin")))
        .containsExactly(outage.getPublicId(), leak.getPublicId());
    assertThat(search(IncidentQuery.builder().text("zeppelin").includeDrafts(true))).hasSize(3);
    assertThat(search(IncidentQuery.builder().text("wyciek klientów")))
        .containsExactly(leak.getPublicId());
    assertThat(search(IncidentQuery.builder().text("zeppelin -dns")))
        .containsExactly(leak.getPublicId());
    assertThat(search(IncidentQuery.builder().severity(Severity.LOW)))
        .containsExactly(outage.getPublicId());
    assertThat(search(IncidentQuery.builder().group("OPS"))).containsExactly(outage.getPublicId());
    assertThat(search(IncidentQuery.builder().category("cred-leak")))
        .containsExactly(leak.getPublicId());
    assertThat(search(IncidentQuery.builder().text(leak.getPublicId().toLowerCase())))
        .containsExactly(leak.getPublicId());
    assertThat(
            search(
                IncidentQuery.builder()
                    .detectedBetween(Instant.now().minus(1, ChronoUnit.DAYS), null)))
        .containsExactly(outage.getPublicId());
    assertThat(search(IncidentQuery.builder().text("nieistniejące-słowo"))).isEmpty();
  }

  private List<String> search(IncidentQuery.Builder query) {
    return incidents.search(query.organization(org).build(), Pageable.ofSize(20)).stream()
        .map(Incident::getPublicId)
        .toList();
  }

  private Incident publish(Incident incident) {
    return incidents.changeStatus(incident.getIncidentId(), IncidentStatus.PUBLISHED);
  }

  private static IncidentDetails details(String title) {
    return details(title, null, Set.of());
  }

  private static IncidentDetails details(String title, String project, Set<String> categories) {
    return new IncidentDetails(
        title, null, null, Severity.MEDIUM, project, Instant.now(), null, categories);
  }
}
