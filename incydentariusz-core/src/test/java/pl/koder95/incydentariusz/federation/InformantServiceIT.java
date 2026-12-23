package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class InformantServiceIT {

  static final String URL = "https://incydenty.example";

  @Autowired InformantService informants;
  @Autowired AssignedOrganizations assigned;
  @Autowired IncidentService incidents;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;
  @Autowired TransactionTemplate transaction;

  AppUser user;
  Organization operator;

  @BeforeEach
  void setUp() {
    user = TestData.user(users, Role.READER);
    operator = organization();
    organizations.createInformantGroup(operator.getSlug());
  }

  @Test
  void registrationNeedsInformantGroup() {
    Organization without = organization();
    assertThatThrownBy(() -> informants.register(without, "X", URL, null))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("INF");
    assertThatThrownBy(() -> informants.register(operator, " ", URL, null))
        .isInstanceOf(RuleViolationException.class);
    for (String url :
        List.of("http://a.example", "https://u:p@a.example", "https://a.example/?x=1", "")) {
      assertThatThrownBy(() -> informants.register(operator, "X", url, null))
          .isInstanceOf(RuleViolationException.class);
    }
    assertThat(informants.operatedBy(operator)).isEmpty();
  }

  @Test
  void numbersAreConsecutiveEvenWhenRegisteredAtOnce() throws Exception {
    int first = number(register());
    assertThat(first).isGreaterThan(Informant.LAST_RESERVED_NUMBER);
    // Nieudana rejestracja nie zostawia luki.
    assertThatThrownBy(() -> informants.register(operator, "X", "ftp://x", null))
        .isInstanceOf(RuleViolationException.class);
    Set<Integer> numbers = new HashSet<>();
    try (var pool = Executors.newFixedThreadPool(4)) {
      Callable<InformantService.Issued> task = this::register;
      for (var result : pool.invokeAll(Collections.nCopies(4, task))) {
        numbers.add(number(result.get()));
      }
    }
    assertThat(numbers).containsExactlyInAnyOrder(first + 1, first + 2, first + 3, first + 4);
  }

  @Test
  void reservedNumbersAreOnlyForKdr() {
    assertThat(informants.freeReservedNumbers(operator)).isEmpty();
    assertThatThrownBy(() -> informants.register(operator, "X", URL, 5))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("KDR");

    Organization kdr = organizations.get("kdr");
    if (!informants.hasGroup(kdr)) {
      organizations.createInformantGroup("kdr");
    }
    assertThat(informants.freeReservedNumbers(kdr)).contains(5).doesNotContain(0, 11);
    Informant reserved = informants.register(kdr, "KDR", URL, 5).informant();
    assertThat(reserved.getCode()).isEqualTo("INF-0005");
    assertThat(reserved.hasReservedNumber()).isTrue();
    assertThat(informants.freeReservedNumbers(kdr)).doesNotContain(5);
    for (int number : new int[] {5, 0, 11}) {
      assertThatThrownBy(() -> informants.register(kdr, "KDR", URL, number))
          .isInstanceOf(RuleViolationException.class);
    }
    // Bez wskazania numeru KDR też dostaje kolejny spoza puli.
    assertThat(number(informants.register(kdr, "KDR", URL, null)))
        .isGreaterThan(Informant.LAST_RESERVED_NUMBER);
  }

  @Test
  void tokenWorksOnlyWhenActiveAndCurrent() {
    InformantService.Issued issued = register();
    String code = issued.informant().getCode();
    String token = issued.token();
    assertThat(token).matches("inf_[A-Za-z0-9_-]{43}");
    assertThat(issued.toString()).doesNotContain(token);
    assertThat(
            jdbc.sql("select token_hash from informant where id = :id")
                .param("id", issued.informant().getId())
                .query(String.class)
                .single())
        .matches("[0-9a-f]{64}");

    assertThat(informants.authenticate(token)).isEmpty();
    informants.activate(code);
    assertThat(informants.authenticate(token)).map(Informant::getCode).contains(code);
    informants.suspend(code);
    assertThat(informants.authenticate(token)).isEmpty();
    informants.activate(code);

    String rotated = informants.rotateToken(code).token();
    assertThat(informants.authenticate(token)).isEmpty();
    assertThat(informants.authenticate(rotated)).isPresent();
    informants.revokeToken(code);
    assertThat(informants.authenticate(rotated)).isEmpty();
    assertThat(informants.get(code).getTokenIssuedAt()).isNull();
    for (String wrong : new String[] {null, "", "inf_", "inf_" + "a".repeat(43)}) {
      assertThat(informants.authenticate(wrong)).isEmpty();
    }
  }

  @Test
  void assignedOrganizationGetsNoNumbersFromCentral() {
    String code = register().informant().getCode();
    Organization organization = organization();
    organizations.createGroup(organization.getSlug(), "web", "Web", null);
    informants.assign(code, organization.getSlug());
    assertThat(assigned.informantOf(organization)).contains(code);
    assertThat(assigned.ids()).contains(organization.getId());
    assertThat(informants.get(code).getOrganizations())
        .extracting(Organization::getSlug)
        .containsExactly(organization.getSlug());
    // Komunikat widzi zespół organizacji, więc nie może wskazywać informatora.
    assertThatThrownBy(() -> report(organization))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageNotContaining("INF-");
    assertThat(
            jdbc.sql("select count(*) from incident where owner_organization_id = :id")
                .param("id", organization.getId())
                .query(Long.class)
                .single())
        .isZero();

    String other = register().informant().getCode();
    assertThatThrownBy(() -> informants.assign(other, organization.getSlug()))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining(code);
    assertThatThrownBy(() -> informants.unassign(other, organization.getSlug()))
        .isInstanceOf(ResourceNotFoundException.class);
    informants.unassign(code, organization.getSlug());
    report(organization);

    // Ma już numer nadany w centrali, więc informator mógłby go powtórzyć.
    assertThatThrownBy(() -> informants.assign(code, organization.getSlug()))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("ma już incydenty");
  }

  @Test
  void assignmentWaitsForIncidentBeingReported() throws Exception {
    String code = register().informant().getCode();
    Organization organization = organization();
    organizations.createGroup(organization.getSlug(), "web", "Web", null);
    CountDownLatch reported = new CountDownLatch(1);
    CountDownLatch finish = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var reporting =
          pool.submit(() ->
              transaction.executeWithoutResult(tx -> {
                report(organization);
                reported.countDown();
                await(finish);
              }));
      await(reported);
      var assigning = pool.submit(() -> informants.assign(code, organization.getSlug()));
      Thread.sleep(300);
      assertThat(assigning.isDone()).isFalse();
      finish.countDown();
      reporting.get(10, TimeUnit.SECONDS);
      assertThatThrownBy(() -> assigning.get(10, TimeUnit.SECONDS))
          .hasCauseInstanceOf(RuleViolationException.class);
    }
  }

  @Test
  void unknownCodesAreNotFound() {
    String code = register().informant().getCode();
    assertThat(informants.get(code.toLowerCase()).getCode()).isEqualTo(code);
    for (String wrong : new String[] {null, "INF-9999", "INF-12", "bzdura"}) {
      assertThatThrownBy(() -> informants.get(wrong)).isInstanceOf(ResourceNotFoundException.class);
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private void report(Organization organization) {
    incidents.create(
        organization.getSlug(),
        "web",
        new IncidentDetails(
            "Incydent", null, null, Severity.LOW, null, Instant.now(), null, Set.of()),
        user);
  }

  private InformantService.Issued register() {
    return informants.register(operator, "Informator", URL + "/", null);
  }

  private Organization organization() {
    return organizations.create(uniqueSlug(), "Organizacja", user);
  }

  private static int number(InformantService.Issued issued) {
    assertThat(issued.informant().getBaseUrl()).isEqualTo(URL);
    return Integer.parseInt(issued.informant().getCode().substring(4));
  }
}
